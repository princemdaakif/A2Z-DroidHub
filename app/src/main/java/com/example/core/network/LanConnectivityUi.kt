package com.example.core.network

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubSetupBanner
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import kotlinx.coroutines.launch

@Composable
fun LanPermissionBanner(
    missingPermissions: List<String>,
    onRequestPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (missingPermissions.isEmpty()) return
    val t = droidHubTokens()
    DroidHubSetupBanner(
        title = "Local network access needed",
        description = "Allow Nearby Wi-Fi access so DroidHub can read your active IP and share links over Wi-Fi.",
        actionLabel = "Allow access",
        onAction = onRequestPermissions,
        icon = Icons.Rounded.Security,
        accent = t.warning,
        actionTestTag = "lan_grant_permission_btn",
        modifier = modifier
    )
}

@Composable
fun LanServerControlCard(
    serviceId: String,
    serviceLabel: String,
    activePort: Int,
    qrGenerator: (String) -> Bitmap?,
    onNotify: (String) -> Unit,
    extraUrlSuffix: String = "",
    initiallyExpanded: Boolean = true,
    onRequestDirectHotspot: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    val snapshot by LanServerRegistry.networkSnapshot.collectAsStateWithLifecycle()
    val toolStatuses by LanServerRegistry.toolStatuses.collectAsStateWithLifecycle()

    val status = toolStatuses[serviceId]
    var expanded by remember(serviceId) { mutableStateOf(initiallyExpanded) }

    LaunchedEffect(activePort, snapshot.updatedAtMs) {
        LanServerRegistry.refreshNetworkSnapshot(context)
    }

    val effectiveUrls: List<LanInterfaceUrl> = remember(status, snapshot, activePort, extraUrlSuffix) {
        val currentUrls = status?.urls.orEmpty()
        if (currentUrls.isNotEmpty()) {
            currentUrls.map { item ->
                if (extraUrlSuffix.isNotBlank() && !item.url.contains(extraUrlSuffix)) {
                    item.copy(url = item.url + extraUrlSuffix)
                } else {
                    item
                }
            }
        } else if (activePort > 0) {
            snapshot.addresses.map { entry ->
                LanInterfaceUrl(entry, entry.httpUrl(activePort, extraUrlSuffix))
            }
        } else {
            emptyList()
        }
    }

    val selectedUrlEntry = remember(effectiveUrls, status?.selectedIp) {
        effectiveUrls.firstOrNull { it.entry.ipAddress == status?.selectedIp }
            ?: effectiveUrls.firstOrNull()
    }
    val displayUrl = selectedUrlEntry?.url.orEmpty()
    val qrBitmap = remember(displayUrl) {
        if (displayUrl.startsWith("http://")) qrGenerator(displayUrl) else null
    }

    val isConnected = status?.hasDeviceConnected == true
    val selfCheckFailed = status?.selfCheckPassed == false

    DroidHubCard(modifier = modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(DroidHubShapes.InnerCard)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("${serviceId}_browser_card_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Open on PC or phone browser",
                        style = DroidHubType.itemTitle,
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitleText = when {
                        isConnected -> "Connected${status?.lastClientIp?.let { " · $it" }.orEmpty()}"
                        displayUrl.isNotBlank() -> displayUrl
                        else -> "Waiting for Wi-Fi or hotspot link"
                    }
                    Text(
                        text = subtitleText,
                        style = DroidHubType.caption.copy(
                            fontFamily = if (!isConnected && displayUrl.isNotBlank()) FontFamily.Monospace else FontFamily.Default
                        ),
                        color = if (isConnected) t.success else t.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            LanServerRegistry.refreshNetworkSnapshot(context)
                            onNotify("Network links refreshed")
                        },
                        modifier = Modifier.size(48.dp).testTag("${serviceId}_refresh_ip_btn")
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "Refresh IP addresses",
                            tint = t.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    val badgeColor = if (isConnected) t.success else t.warning
                    Surface(
                        shape = CircleShape,
                        color = badgeColor.copy(alpha = t.iconBoxAlpha),
                        modifier = Modifier.testTag("${serviceId}_connection_status_pill")
                    ) {
                        Text(
                            text = if (isConnected) "Connected" else if (expanded) "Hide" else "Show QR",
                            style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp),
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (expanded) {
                if (snapshot.isExternalVpnActive) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DroidHubShapes.InnerCard)
                            .background(t.error.copy(alpha = t.iconBoxAlpha))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.VpnLock, contentDescription = null, tint = t.error, modifier = Modifier.size(18.dp))
                        Text(
                            text = "VPN is active. Turn off VPN or use Direct Hotspot if the link will not open.",
                            style = DroidHubType.caption,
                            color = t.error,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (selfCheckFailed) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DroidHubShapes.InnerCard)
                            .background(t.warning.copy(alpha = t.iconBoxAlpha))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = t.warning, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Local link check took too long. Try Hotspot or USB tethering below.",
                            style = DroidHubType.caption,
                            color = t.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (effectiveUrls.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        effectiveUrls.forEach { item ->
                            val selected = item.entry.ipAddress == selectedUrlEntry?.entry?.ipAddress
                            DroidHubChip(
                                label = "${item.entry.label} · ${item.entry.ipAddress}",
                                selected = selected,
                                onClick = { LanServerRegistry.selectInterfaceIp(serviceId, item.entry.ipAddress) }
                            )
                        }
                    }
                }

                if (displayUrl.isNotBlank()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        qrBitmap?.let { bmp ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "$serviceLabel QR code",
                                    modifier = Modifier
                                        .size(176.dp)
                                        .padding(10.dp)
                                )
                            }
                        }

                        Surface(
                            shape = DroidHubShapes.InnerCard,
                            color = t.cardSub,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DroidHubShapes.InnerCard)
                                .clickable {
                                    copyToClipboard(context, "$serviceLabel URL", displayUrl)
                                    onNotify("Link copied to clipboard")
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    selectedUrlEntry?.entry?.let { entry ->
                                        val prefix = NetworkAddressResolver.ipv4Prefix24(entry.ipAddress)
                                        Text(
                                            text = if (prefix != null) "${entry.displayTitle} · Subnet ${prefix}.x" else entry.displayTitle,
                                            style = DroidHubType.caption,
                                            color = t.textSecondary
                                        )
                                    }
                                    Text(
                                        text = displayUrl,
                                        style = DroidHubType.itemTitle.copy(fontFamily = FontFamily.Monospace),
                                        color = t.accent,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("${serviceId}_url_text")
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        copyToClipboard(context, "$serviceLabel URL", displayUrl)
                                        onNotify("Link copied to clipboard")
                                    },
                                    modifier = Modifier.size(48.dp).testTag("${serviceId}_copy_url_btn")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy link", tint = t.accent)
                                }
                            }
                        }

                        selectedUrlEntry?.entry?.let { entry ->
                            val prefix = NetworkAddressResolver.ipv4Prefix24(entry.ipAddress)
                            if (prefix != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(DroidHubShapes.InnerCard)
                                        .background(t.accent.copy(alpha = t.iconBoxAlpha * 0.7f))
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Info, contentDescription = null, tint = t.accent, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Open ${entry.ipAddress}:$activePort on ${snapshot.wifiSsid.ifBlank { "the same Wi-Fi" }}. If blocked by a router, use Hotspot or USB tethering.",
                                        style = DroidHubType.caption,
                                        color = t.textPrimary
                                    )
                                }
                            }
                        }

                        Text(
                            text = LanServerRegistry.BROWSER_HTTP_NOTE,
                            style = DroidHubType.caption,
                            color = t.textSecondary,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DroidHubShapes.InnerCard)
                            .background(t.error.copy(alpha = t.iconBoxAlpha))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "No Wi-Fi or hotspot found. Connect to Wi-Fi, turn on Hotspot, or use USB tethering below.",
                            style = DroidHubType.caption,
                            color = t.error
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DroidHubSecondaryButton(
                        label = if (onRequestDirectHotspot != null) "Direct Hotspot" else "Hotspot",
                        icon = Icons.Rounded.WifiTethering,
                        onClick = {
                            if (onRequestDirectHotspot != null) {
                                onRequestDirectHotspot()
                            } else {
                                runCatching { context.startActivity(LanServerRegistry.buildHotspotSettingsIntent()) }
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("${serviceId}_use_hotspot_btn")
                    )

                    DroidHubSecondaryButton(
                        label = "USB Tethering",
                        onClick = {
                            runCatching { context.startActivity(LanServerRegistry.buildTetheringSettingsIntent(context)) }
                        },
                        modifier = Modifier.weight(1f).testTag("${serviceId}_use_usb_tether_btn")
                    )
                }
            }
        }
    }
}

@Composable
fun ConnectionDoctorDialog(
    serviceId: String,
    serviceLabel: String,
    activePort: Int,
    selectedIp: String? = null,
    onDismiss: () -> Unit,
    onOpenSleepGuide: () -> Unit = {}
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<ConnectionDoctorReport?>(null) }
    var running by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun reRun() {
        running = true
        errorMsg = null
        scope.launch {
            runCatching {
                LanServerRegistry.runConnectionDoctor(
                    context = context,
                    serviceId = serviceId,
                    serviceLabel = serviceLabel,
                    activePort = activePort,
                    selectedHostIp = selectedIp
                )
            }.onSuccess {
                report = it
            }.onFailure { err ->
                errorMsg = err.localizedMessage ?: "Could not finish connection checks."
            }
            running = false
        }
    }

    LaunchedEffect(serviceId, activePort, selectedIp) { reRun() }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DroidHubShapes.Hero,
        containerColor = t.card,
        titleContentColor = t.textPrimary,
        textContentColor = t.textPrimary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DroidHubIconBox(icon = Icons.Rounded.HealthAndSafety, tint = t.accent, size = 36.dp, iconSize = 18.dp)
                Text("Connection Doctor", style = DroidHubType.cardTitle, color = t.textPrimary)
            }
        },
        text = {
            when {
                running && report == null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = t.accent)
                        Spacer(Modifier.width(12.dp))
                        Text("Checking Wi-Fi, ports and VPN…", style = DroidHubType.body, color = t.textSecondary)
                    }
                }
                errorMsg != null && report == null -> {
                    Text(errorMsg.orEmpty(), style = DroidHubType.body, color = t.error)
                }
                else -> {
                    val rep = report
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 440.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (rep != null) {
                            val headColor = if (rep.overallReachable) t.success else t.warning
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(DroidHubShapes.InnerCard)
                                    .background(headColor.copy(alpha = t.iconBoxAlpha))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = if (rep.overallReachable) {
                                        "Local check passed (${rep.selfTestLatencyMs} ms)"
                                    } else {
                                        "Action needed before another device can connect"
                                    },
                                    style = DroidHubType.itemTitle,
                                    color = headColor
                                )
                                if (rep.testedUrl.isNotBlank()) {
                                    Text(
                                        rep.testedUrl,
                                        style = DroidHubType.caption.copy(fontFamily = FontFamily.Monospace),
                                        color = t.textSecondary
                                    )
                                }
                            }

                            rep.checks.forEach { check ->
                                val tint = when {
                                    check.passed -> t.success
                                    check.isWarningOnly -> t.warning
                                    else -> t.error
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(DroidHubShapes.InnerCard)
                                        .background(t.cardSub)
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = when {
                                            check.passed -> Icons.Rounded.CheckCircle
                                            check.isWarningOnly -> Icons.Rounded.WarningAmber
                                            else -> Icons.Rounded.ErrorOutline
                                        },
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(check.title, style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp), color = t.textPrimary)
                                        Text(check.summary, style = DroidHubType.caption, color = tint, fontWeight = FontWeight.Medium)
                                        Text(check.detail, style = DroidHubType.caption, color = t.textSecondary)
                                    }
                                }
                            }

                            HorizontalDivider(color = t.divider)
                            Text("Test from another device", style = DroidHubType.itemTitle, color = t.accent)
                            rep.otherDeviceSteps.forEach { step ->
                                Text(step, style = DroidHubType.caption, color = t.textPrimary)
                            }
                            HorizontalDivider(color = t.divider)
                            Text("Why links can fail", style = DroidHubType.itemTitle, color = t.textPrimary)
                            rep.commonCauses.forEach { cause ->
                                Text("• $cause", style = DroidHubType.caption, color = t.textSecondary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = onOpenSleepGuide,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Sleep guide", color = t.textSecondary) }
                Button(
                    onClick = { reRun() },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = t.heroCard, contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (errorMsg != null) "Try again" else "Re-test", style = DroidHubType.button.copy(fontSize = 13.5.sp))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close", color = t.textSecondary)
            }
        }
    )
}

@Composable
fun BatterySleepGuideDialog(
    batteryExempt: Boolean,
    onRequestIgnoreBatteryOpt: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onDismiss: () -> Unit
) {
    val t = droidHubTokens()

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DroidHubShapes.Hero,
        containerColor = t.card,
        titleContentColor = t.textPrimary,
        textContentColor = t.textPrimary,
        title = { Text("Keep Wi-Fi server awake", style = DroidHubType.cardTitle, color = t.textPrimary) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    if (batteryExempt) {
                        "Battery optimization is off for A2Z DroidHub. Wi-Fi and wake locks stay active during transfers."
                    } else {
                        "Some phones pause background servers when the screen locks. Allow unrestricted battery usage so large transfers finish smoothly."
                    },
                    style = DroidHubType.body,
                    color = if (batteryExempt) t.success else t.textSecondary
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DroidHubShapes.InnerCard)
                        .background(t.cardSub)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Phone settings guide", style = DroidHubType.itemTitle, color = t.accent)
                    Text("• Samsung: App info → Battery → Unrestricted.", style = DroidHubType.caption, color = t.textSecondary)
                    Text("• Xiaomi / POCO / Redmi: Battery saver → No restrictions.", style = DroidHubType.caption, color = t.textSecondary)
                    Text("• Oppo / Realme / OnePlus: Allow background activity.", style = DroidHubType.caption, color = t.textSecondary)
                    Text("• Vivo / iQOO: High background power consumption.", style = DroidHubType.caption, color = t.textSecondary)
                    Text("• Pixel / Stock Android: App battery usage → Unrestricted.", style = DroidHubType.caption, color = t.textSecondary)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onOpenAppInfo, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("App info", color = t.textSecondary)
                }
                if (!batteryExempt) {
                    Button(
                        onClick = onRequestIgnoreBatteryOpt,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = t.heroCard, contentColor = Color.White),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Allow unrestricted", style = DroidHubType.button.copy(fontSize = 13.sp))
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Done", color = t.textSecondary)
            }
        }
    )
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
