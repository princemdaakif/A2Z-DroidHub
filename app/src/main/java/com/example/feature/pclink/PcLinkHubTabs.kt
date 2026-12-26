package com.example.feature.pclink

import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubDialog
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubErrorState
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubSetupBanner
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubTokens
import com.example.core.ui.DroidHubType
import com.example.feature.transfer.TransferCrypto
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.pcLinkOverviewItems(
    context: Context,
    colors: DroidHubTokens,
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
            DroidHubSetupBanner(
                title = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "All Files Access recommended" else "Storage permission needed",
                description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    "Grant access so PC Link can share Downloads, DCIM, or full storage."
                } else {
                    "Allow Read & Write storage permission for Android 9–10."
                },
                actionLabel = "Grant access",
                onAction = onRequestStoragePerm,
                icon = Icons.Rounded.Security,
                accent = colors.warning,
                actionTestTag = "pclink_grant_all_files"
            )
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

            DroidHubCard(modifier = Modifier.testTag("pclink_troubleshoot_card")) {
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
                        DroidHubIconBox(icon = Icons.Rounded.Usb, tint = colors.success, size = 36.dp, iconSize = 18.dp)
                        Text(
                            text = "Ethernet & USB fix",
                            style = DroidHubType.cardTitle,
                            color = colors.textPrimary
                        )
                    }
                    state.selfCheckOk?.let { ok ->
                        val badgeColor = if (ok) colors.success else colors.warning
                        Surface(shape = CircleShape, color = badgeColor.copy(alpha = colors.iconBoxAlpha)) {
                            Text(
                                text = if (ok) "HTTP ready" else "Check port",
                                style = DroidHubType.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (state.isUsbOnlyMode) {
                        "USB Cable mode is active (127.0.0.1). Run the ADB command on your PC or turn on Wi-Fi."
                    } else {
                        val ssidLabel = wifiSsid.takeIf { it.isNotBlank() }?.let { "Wi-Fi $it" } ?: "the same Wi-Fi"
                        "If your PC uses Ethernet while your phone is on $ssidLabel ($effectiveIp), use USB Cable mode below."
                    },
                    style = DroidHubType.caption,
                    color = colors.textSecondary
                )

                if (!state.isUsbOnlyMode && effectiveIp.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = pcIpDraft,
                            onValueChange = { pcIpDraft = it },
                            singleLine = true,
                            label = { Text("Check PC IP") },
                            modifier = Modifier.weight(1f).testTag("pclink_pc_ip_check_input")
                        )
                        DroidHubSecondaryButton(
                            label = "172.x?",
                            onClick = { pcIpDraft = "172.21.12.10" },
                            contentColor = colors.warning
                        )
                    }

                    if (subnetCheck.status != SubnetCheckStatus.EMPTY) {
                        Spacer(Modifier.height(8.dp))
                        val diagTint = when (subnetCheck.status) {
                            SubnetCheckStatus.SAME_SUBNET -> colors.success
                            SubnetCheckStatus.SUBNET_MISMATCH, SubnetCheckStatus.INVALID -> colors.error
                            else -> colors.warning
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DroidHubShapes.InnerCard)
                                .background(diagTint.copy(alpha = colors.iconBoxAlpha))
                                .padding(10.dp)
                                .testTag("pclink_subnet_diagnosis"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(subnetCheck.headline, style = DroidHubType.itemTitle.copy(fontSize = 13.sp), color = diagTint)
                            Text(subnetCheck.advice, style = DroidHubType.caption, color = colors.textPrimary)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = colors.divider)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "USB cable mode (works without Wi-Fi)",
                    style = DroidHubType.sectionLabel,
                    color = colors.success
                )
                Spacer(Modifier.height(8.dp))
                CredentialRow(colors, "Step 1 · Run on PC (ADB)", adbCmd, "pclink_copy_adb_cmd_btn", onCopy)
                Spacer(Modifier.height(8.dp))
                CredentialRow(colors, "Step 2 · Open in PC browser", usbLocalUrl, "pclink_copy_localhost_url_btn", onCopy)
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DroidHubSecondaryButton(
                        label = "USB tethering",
                        onClick = {
                            runCatching { context.startActivity(LanServerRegistry.buildTetheringSettingsIntent(context)) }
                        },
                        modifier = Modifier.weight(1f).testTag("pclink_usb_tether_btn")
                    )
                    DroidHubSecondaryButton(
                        label = "Refresh IP",
                        icon = Icons.Rounded.Refresh,
                        onClick = {
                            PcLinkController.refreshInterfaces(context)
                            onNotify("Network interfaces refreshed")
                        },
                        contentColor = colors.accent,
                        modifier = Modifier.weight(1f).testTag("pclink_refresh_ip_btn")
                    )
                }
            }
        }

        item(key = "pclink_pin_status") {
            DroidHubCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (state.pinLockEnabled) "Browser PIN" else "Open LAN access",
                            style = DroidHubType.caption,
                            color = colors.textSecondary
                        )
                        Text(
                            text = if (state.pinLockEnabled) state.pin4 else "PIN disabled",
                            style = DroidHubType.pageTitle.copy(fontFamily = FontFamily.Monospace, fontSize = 24.sp),
                            color = if (state.pinLockEnabled) colors.accent else colors.warning
                        )
                    }
                    val modeColor = if (state.readOnlyEnabled) colors.warning else colors.success
                    Surface(shape = CircleShape, color = modeColor.copy(alpha = colors.iconBoxAlpha)) {
                        Text(
                            text = if (state.readOnlyEnabled) "Read-only" else "Read & write",
                            style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = modeColor,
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

        DroidHubCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DroidHubIconBox(icon = Icons.Rounded.Folder, tint = colors.accent, size = 36.dp, iconSize = 18.dp)
                Text("Shared folder", style = DroidHubType.cardTitle, color = colors.textPrimary)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (state.isRunning) "Stop the server to change the shared folder." else "Pick what your PC browser and FTP client can view.",
                style = DroidHubType.caption,
                color = colors.textSecondary
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PcLinkRootPreset.entries.forEach { preset ->
                    DroidHubChip(
                        label = preset.label,
                        selected = state.rootPreset == preset,
                        enabled = !state.isRunning,
                        onClick = {
                            if (preset == PcLinkRootPreset.CUSTOM) {
                                showCustomDialog = true
                            } else {
                                PcLinkController.setRootPreset(context, preset)
                                onNotify("Shared folder set to ${preset.label}")
                            }
                        },
                        modifier = Modifier.testTag("pclink_root_${preset.id}")
                    )
                }
            }
        }

        if (showCustomDialog) {
            DroidHubDialog(
                title = "Custom folder",
                onDismissRequest = { showCustomDialog = false },
                confirmLabel = "Save",
                onConfirm = {
                    PcLinkController.setCustomRootPath(context, customPathDraft)
                    showCustomDialog = false
                    onNotify("Custom folder saved")
                },
                dismissLabel = "Cancel"
            ) {
                Text(
                    text = "Enter an existing folder path (for example /storage/emulated/0/Music).",
                    style = DroidHubType.caption,
                    color = colors.textSecondary
                )
                OutlinedTextField(
                    value = customPathDraft,
                    onValueChange = { customPathDraft = it },
                    singleLine = true,
                    label = { Text("Folder path") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    item(key = "pclink_controls") {
        DroidHubCard {
            Text("Security & battery", style = DroidHubType.cardTitle, color = colors.textPrimary)
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingToggleRow(
                    colors = colors,
                    title = "4-digit PIN lock",
                    subtitle = "Ask for a PIN before browsing or syncing clipboard",
                    checked = state.pinLockEnabled,
                    enabled = !state.isRunning,
                    tag = "pclink_pin_toggle",
                    onToggle = { PcLinkController.setPinLockPreference(context, it) }
                )
                SettingToggleRow(
                    colors = colors,
                    title = "Read-only guest mode",
                    subtitle = "Allow downloads while blocking uploads and deletes",
                    checked = state.readOnlyEnabled,
                    enabled = true,
                    tag = "pclink_readonly_toggle",
                    onToggle = { PcLinkController.toggleReadOnly(context, it) }
                )
                SettingToggleRow(
                    colors = colors,
                    title = "Companion FTP server",
                    subtitle = "Port 2121 for Windows Explorer, FileZilla, or Solid Explorer",
                    checked = state.ftpEnabled,
                    enabled = true,
                    tag = "pclink_ftp_toggle",
                    onToggle = { PcLinkController.toggleFtp(context, it) }
                )
                HorizontalDivider(color = colors.divider)
                Text("Auto-stop timer", style = DroidHubType.itemTitle, color = colors.textPrimary)
                Text(
                    text = "Stops the server when idle to save battery.",
                    style = DroidHubType.caption,
                    color = colors.textSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PcLinkIdleTimeout.entries.forEach { opt ->
                        DroidHubChip(
                            label = opt.label,
                            selected = state.idleTimeoutMinutes == opt.minutes,
                            onClick = {
                                PcLinkController.setIdleTimeoutMinutes(context, opt.minutes)
                                onNotify("Auto-stop set to ${opt.label}")
                            },
                            modifier = Modifier.testTag("pclink_idle_${opt.minutes}")
                        )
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
                Text("Recent activity", style = DroidHubType.sectionLabel, color = colors.textSecondary)
                TextButton(
                    onClick = { PcLinkController.clearActivityLog() },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Clear", color = colors.accent)
                }
            }
        }
        items(state.activityLog.take(8), key = { "act_${it.id}" }) { entry ->
            val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
            DroidHubCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(timeStr, style = DroidHubType.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp), color = colors.textMuted)
                    Text(entry.message, style = DroidHubType.caption, color = colors.textPrimary, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

internal fun LazyListScope.ftpHubItems(
    context: Context,
    colors: DroidHubTokens,
    state: PcLinkState,
    activeIp: String,
    effectiveFtpUrl: String,
    onCopy: (String, String) -> Unit
) {
    item(key = "ftp_status_card") {
        DroidHubCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DroidHubIconBox(
                    icon = Icons.Rounded.FolderShared,
                    tint = if (state.ftpEnabled) colors.success else colors.textSecondary,
                    size = 42.dp,
                    iconSize = 20.dp
                )
                Column(Modifier.weight(1f)) {
                    Text("FTP server", style = DroidHubType.cardTitle, color = colors.textPrimary)
                    Text(
                        when {
                            state.isRunning && state.ftpEnabled -> "${state.ftpActiveClients} client(s) connected · Port ${state.ftpPort}"
                            state.ftpEnabled -> "Enabled · Starts with PC Link"
                            else -> "Off · Turn on for FileZilla or Explorer"
                        },
                        style = DroidHubType.caption,
                        color = colors.textSecondary
                    )
                }
                Switch(
                    checked = state.ftpEnabled,
                    onCheckedChange = { PcLinkController.toggleFtp(context, it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = colors.heroCard,
                        uncheckedThumbColor = Color.White,
                        uncheckedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.testTag("ftp_tab_toggle")
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(DroidHubShapes.InnerCard)
                    .background(colors.warning.copy(alpha = colors.iconBoxAlpha))
                    .padding(10.dp)
            ) {
                Text(
                    text = "Modern browsers no longer open ftp:// links. Use the PC Link tab in browsers, or an FTP app with the details below.",
                    style = DroidHubType.caption,
                    color = colors.textPrimary
                )
            }
        }
    }

    if (state.isRunning && state.ftpEnabled && effectiveFtpUrl.isNotBlank()) {
        item(key = "ftp_credentials_card") {
            var guideTab by remember { mutableIntStateOf(0) }
            DroidHubCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CredentialRow(colors, "FTP URL", effectiveFtpUrl, "pclink_copy_ftp_url_btn", onCopy)
                    CredentialRow(colors, "Host", activeIp, "ftp_copy_host_btn", onCopy)
                    CredentialRow(colors, "Port", state.ftpPort.toString(), "ftp_copy_port_btn", onCopy)
                    CredentialRow(colors, "Username", "droidhub", "ftp_copy_user_btn", onCopy)
                    CredentialRow(colors, "Password", state.pin4, "ftp_copy_pass_btn", onCopy)

                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Explorer", "FileZilla", "Android").forEachIndexed { idx, label ->
                            DroidHubChip(label = label, selected = guideTab == idx, onClick = { guideTab = idx })
                        }
                    }
                    val steps = when (guideTab) {
                        0 -> listOf(
                            "1. Open Windows File Explorer (Win + E).",
                            "2. Paste $effectiveFtpUrl in the address bar and press Enter.",
                            "3. Sign in with droidhub and password ${state.pin4}."
                        )
                        1 -> listOf(
                            "1. Open FileZilla on Windows, macOS, or Linux.",
                            "2. Enter Host $activeIp, Port ${state.ftpPort}, User droidhub, Pass ${state.pin4}.",
                            "3. Click Quickconnect."
                        )
                        else -> listOf(
                            "1. Open Solid Explorer, Material Files, or Cx File Explorer.",
                            "2. Add → Network Storage → FTP.",
                            "3. Enter Host $activeIp, Port ${state.ftpPort}, User droidhub, Pass ${state.pin4}."
                        )
                    }
                    steps.forEach { Text(it, style = DroidHubType.caption, color = colors.textSecondary) }
                }
            }
        }
    }
}

internal fun LazyListScope.clipboardHubItems(
    context: Context,
    colors: DroidHubTokens,
    state: PcLinkState,
    onCopy: (String, String) -> Unit,
    onNotify: (String) -> Unit
) {
    item(key = "clipboard_sync_composer") {
        var draftText by remember { mutableStateOf("") }
        DroidHubCard {
            Text("Shared clipboard", style = DroidHubType.cardTitle, color = colors.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (state.isRunning) "Text sent here syncs immediately with your PC browser." else "Start PC Link to sync text with your PC.",
                style = DroidHubType.caption,
                color = colors.textSecondary
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = draftText,
                onValueChange = { draftText = it },
                placeholder = { Text("Paste a link, code snippet, or note…") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth().testTag("pclink_clipboard_input")
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DroidHubPrimaryButton(
                    label = if (draftText.isNotBlank()) "Send note" else "Send phone clip",
                    icon = Icons.Rounded.Send,
                    onClick = {
                        if (draftText.isNotBlank()) {
                            PcLinkController.pushPhoneClipboardToPc(context, draftText)
                            draftText = ""
                            onNotify("Sent to shared clipboard")
                        } else {
                            val ok = PcLinkController.pushPhoneClipboardToPc(context)
                            onNotify(if (ok) "Shared phone clipboard" else "Phone clipboard is empty")
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("pclink_clipboard_push_btn")
                )
                DroidHubSecondaryButton(
                    label = "Load",
                    onClick = {
                        val clip = PcLinkController.refreshPhoneClipboard(context)
                        if (clip.isNotBlank()) draftText = clip
                        onNotify(if (clip.isNotBlank()) "Loaded current clipboard" else "Clipboard is empty")
                    }
                )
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
                Text("Synced history", style = DroidHubType.sectionLabel, color = colors.textSecondary)
                TextButton(
                    onClick = { PcLinkController.clearClipboardHistory() },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Clear all", color = colors.error)
                }
            }
        }
        items(state.clipboardHistory, key = { "clip_${it.id}" }) { item ->
            val ts = SimpleDateFormat("HH:mm", Locale.US).format(Date(item.timestampMs))
            DroidHubCard(contentPadding = PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${item.source} · $ts",
                            style = DroidHubType.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = if (item.source == "PC") colors.success else colors.accent
                        )
                        Text(
                            text = item.text,
                            style = DroidHubType.caption,
                            color = colors.textPrimary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { onCopy("Clipboard item", item.text) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy text", tint = colors.accent)
                    }
                    IconButton(
                        onClick = { PcLinkController.removeClipboardItem(item.id) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete item", tint = colors.textSecondary)
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.doctorHubItems(
    context: Context,
    colors: DroidHubTokens,
    report: ConnectionDoctorReport?,
    isRunning: Boolean,
    errorMsg: String?,
    batteryExempt: Boolean,
    logs: List<LanRequestLogEntry>,
    onRunDoctor: () -> Unit,
    onCopyLogs: () -> Unit,
    onClearLogs: () -> Unit
) {
    item(key = "doctor_actions") {
        DroidHubCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DroidHubIconBox(icon = Icons.Rounded.HealthAndSafety, tint = colors.accent, size = 38.dp, iconSize = 20.dp)
                    Text("Connection doctor", style = DroidHubType.cardTitle, color = colors.textPrimary)
                }
                if (report != null && report.selfTestLatencyMs > 0L) {
                    Text(
                        text = "${report.selfTestLatencyMs} ms",
                        style = DroidHubType.caption.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
                        color = colors.success
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DroidHubPrimaryButton(
                    label = if (isRunning) "Checking…" else "Run checks",
                    icon = Icons.Rounded.Refresh,
                    loading = isRunning,
                    onClick = onRunDoctor,
                    modifier = Modifier.weight(1f).testTag("doctor_run_btn")
                )
                DroidHubSecondaryButton(
                    label = "Wi-Fi",
                    icon = Icons.Rounded.Wifi,
                    onClick = { runCatching { context.startActivity(LanServerRegistry.buildWifiSettingsIntent()) } }
                )
            }
            if (!batteryExempt) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DroidHubShapes.InnerCard)
                        .background(colors.warning.copy(alpha = colors.iconBoxAlpha))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = colors.warning)
                    Text(
                        text = "Battery saver can pause transfers when the screen locks.",
                        style = DroidHubType.caption,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            runCatching { context.startActivity(LanServerRegistry.buildBatteryOptimizationIntent(context)) }
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Fix", color = colors.warning, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (errorMsg != null) {
        item(key = "doctor_err") {
            DroidHubErrorState(
                title = "Checks failed",
                message = errorMsg,
                onRetry = onRunDoctor
            )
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
                check.passed -> colors.success
                check.isWarningOnly -> colors.warning
                else -> colors.error
            }
            DroidHubCard(contentPadding = PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(icon, contentDescription = check.title, tint = tint, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(check.title, style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp), color = colors.textPrimary)
                        Text(check.summary, style = DroidHubType.caption, color = colors.textSecondary)
                        if (!check.passed && check.fixHint.isNotBlank()) {
                            Text(check.fixHint, style = DroidHubType.caption, color = tint)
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
            Text("Request log (${logs.size})", style = DroidHubType.sectionLabel, color = colors.textSecondary)
            Row {
                TextButton(onClick = onCopyLogs, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Copy", color = colors.accent)
                }
                TextButton(onClick = onClearLogs, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Clear", color = colors.textSecondary)
                }
            }
        }
    }

    if (logs.isEmpty()) {
        item(key = "doctor_logs_empty") {
            DroidHubEmptyState(
                icon = Icons.Rounded.HealthAndSafety,
                title = "No requests yet",
                description = "Start PC Link and open the link on your computer to see HTTP logs here."
            )
        }
    } else {
        items(logs.take(15), key = { "log_${it.id}" }) { entry ->
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
            DroidHubCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(ts, style = DroidHubType.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp), color = colors.textMuted)
                    Text(
                        text = "${entry.method} ${entry.path}",
                        style = DroidHubType.caption,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = entry.statusCode.toString(),
                        style = DroidHubType.caption.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                        color = if (entry.statusCode < 400) colors.success else colors.error
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    colors: DroidHubTokens,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = DroidHubType.itemTitle, color = if (enabled) colors.textPrimary else colors.textMuted)
            Text(subtitle, style = DroidHubType.caption, color = colors.textSecondary)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = colors.heroCard,
                uncheckedThumbColor = Color.White,
                uncheckedBorderColor = Color.Transparent
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun CredentialRow(
    colors: DroidHubTokens,
    label: String,
    value: String,
    copyTag: String,
    onCopy: (String, String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DroidHubShapes.InnerCard)
            .background(colors.cardSub)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = DroidHubType.caption.copy(fontSize = 11.sp), color = colors.textSecondary)
            Text(
                text = value,
                style = DroidHubType.itemTitle.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                color = colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = { onCopy(label, value) },
            modifier = Modifier.size(48.dp).testTag(copyTag)
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label", tint = colors.success)
        }
    }
}
