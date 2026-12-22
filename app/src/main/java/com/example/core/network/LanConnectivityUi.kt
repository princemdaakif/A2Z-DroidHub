package com.example.core.network

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DsType
import com.example.feature.dashboard.ObsidianPalette
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LanPermissionBanner(
    missingPermissions: List<String>,
    onRequestPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (missingPermissions.isEmpty()) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.CatStorage.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Rounded.Security,
                contentDescription = null,
                tint = ObsidianPalette.CatStorage
            )
            Column(Modifier.weight(1f)) {
                Text(
                    "Local Network permission needed",
                    style = DsType.titleSmall,
                    color = ObsidianPalette.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Allow Nearby Wi-Fi / Local Network access so DroidHub can read your active Wi-Fi IP and host links on your local network.",
                    style = DsType.bodySmall,
                    color = ObsidianPalette.TextSecondary
                )
            }
            Button(
                onClick = onRequestPermissions,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ObsidianPalette.CatTransfer,
                    contentColor = ObsidianPalette.Background
                ),
                modifier = Modifier.testTag("lan_grant_permission_btn")
            ) {
                Text("Allow", fontWeight = FontWeight.Bold)
            }
        }
    }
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

    val emerald = ObsidianPalette.CatBattery
    val cyan = ObsidianPalette.CatTransfer
    val amber = Color(0xFFFBBF24)
    val rose = ObsidianPalette.CatMedia
    val isConnected = status?.hasDeviceConnected == true
    val selfCheckFailed = status?.selfCheckPassed == false

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(
            1.dp,
            if (isConnected) emerald.copy(alpha = 0.5f) else cyan.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Collapsible header: "Open on PC / Any Phone Browser" + compact status pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("${serviceId}_browser_card_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Open on PC / Any Phone Browser",
                        style = DsType.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitleText = when {
                        isConnected -> "Device connected${status?.lastClientIp?.let { " · $it" }.orEmpty()}"
                        displayUrl.isNotBlank() -> displayUrl
                        else -> "Waiting for Wi-Fi or Hotspot link"
                    }
                    Text(
                        text = subtitleText,
                        style = DsType.labelSmall.copy(
                            fontFamily = if (!isConnected && displayUrl.isNotBlank()) FontFamily.Monospace else FontFamily.Default
                        ),
                        color = if (isConnected) emerald else cyan,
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
                            modifier = Modifier.testTag("${serviceId}_refresh_ip_btn")
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Refresh IP addresses",
                                tint = cyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = (if (isConnected) emerald else amber).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, (if (isConnected) emerald else amber).copy(alpha = 0.38f)),
                            modifier = Modifier.testTag("${serviceId}_connection_status_pill")
                        ) {
                            Text(
                                text = if (isConnected) "Connected" else if (expanded) "Hide" else "Show QR",
                                style = DsType.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isConnected) emerald else amber,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                if (expanded) {
                if (snapshot.isExternalVpnActive) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = rose.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, rose.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.VpnLock, contentDescription = null, tint = rose, modifier = Modifier.size(18.dp))
                            Text(
                                text = "VPN is active — turn off VPN or use Auto Direct Hotspot if link won't open.",
                                style = DsType.bodySmall,
                                color = rose,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (selfCheckFailed) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, amber.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = amber, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Local HTTP check delayed. If your router blocks devices, tap Direct Hotspot or USB Mode below.",
                                style = DsType.bodySmall,
                                color = ObsidianPalette.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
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
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    LanServerRegistry.selectInterfaceIp(serviceId, item.entry.ipAddress)
                                },
                                label = {
                                    Text(
                                        "${item.entry.label} · ${item.entry.ipAddress}",
                                        style = DsType.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianPalette.Background,
                                    labelColor = ObsidianPalette.TextSecondary,
                                    selectedContainerColor = cyan.copy(alpha = 0.16f),
                                    selectedLabelColor = cyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = ObsidianPalette.Border,
                                    selectedBorderColor = cyan.copy(alpha = 0.55f)
                                )
                            )
                        }
                    }
                }

                if (displayUrl.isNotBlank()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianPalette.Background,
                            border = BorderStroke(1.dp, ObsidianPalette.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    copyToClipboard(context, "$serviceLabel URL", displayUrl)
                                    onNotify("Link copied to clipboard")
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    selectedUrlEntry?.entry?.let { entry ->
                                        val prefix = NetworkAddressResolver.ipv4Prefix24(entry.ipAddress)
                                        Text(
                                            text = if (prefix != null) {
                                                "${entry.displayTitle} · Subnet ${prefix}.x"
                                            } else {
                                                entry.displayTitle
                                            },
                                            style = DsType.labelSmall,
                                            color = ObsidianPalette.TextSecondary
                                        )
                                    }
                                    Text(
                                        text = displayUrl,
                                        style = DsType.titleSmall.copy(fontFamily = FontFamily.Monospace),
                                        fontWeight = FontWeight.Bold,
                                        color = cyan,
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
                                    modifier = Modifier.testTag("${serviceId}_copy_url_btn")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy link", tint = cyan)
                                }
                            }
                        }

                        selectedUrlEntry?.entry?.let { entry ->
                            val prefix = NetworkAddressResolver.ipv4Prefix24(entry.ipAddress)
                            if (prefix != null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = cyan.copy(alpha = 0.08f),
                                    border = BorderStroke(1.dp, cyan.copy(alpha = 0.25f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Type exact IP ${entry.ipAddress}:$activePort — if your PC is on Ethernet (e.g. 172.x or 10.x), connect PC to ${snapshot.wifiSsid.ifBlank { "this Wi-Fi" }} or use USB Cable below.",
                                        style = DsType.bodySmall,
                                        color = ObsidianPalette.TextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = cyan, modifier = Modifier.size(15.dp))
                            Text(
                                text = LanServerRegistry.BROWSER_HTTP_NOTE,
                                style = DsType.bodySmall,
                                color = ObsidianPalette.TextSecondary
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = rose.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, rose.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "No active Wi-Fi or Hotspot link found. Connect to Wi-Fi, tap Hotspot, or plug USB Cable below.",
                            style = DsType.bodySmall,
                            color = rose,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (onRequestDirectHotspot != null) {
                                onRequestDirectHotspot()
                            } else {
                                runCatching { context.startActivity(LanServerRegistry.buildHotspotSettingsIntent()) }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("${serviceId}_use_hotspot_btn")
                    ) {
                        Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp), tint = emerald)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (onRequestDirectHotspot != null) {
                                "Direct Hotspot"
                            } else {
                                "Hotspot"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching { context.startActivity(LanServerRegistry.buildTetheringSettingsIntent(context)) }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("${serviceId}_use_usb_tether_btn")
                    ) {
                        Text(
                            text = "USB Tethering",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<ConnectionDoctorReport?>(null) }
    var running by remember { mutableStateOf(true) }

    fun reRun() {
        running = true
        scope.launch {
            report = LanServerRegistry.runConnectionDoctor(
                context = context,
                serviceId = serviceId,
                serviceLabel = serviceLabel,
                activePort = activePort,
                selectedHostIp = selectedIp
            )
            running = false
        }
    }

    LaunchedEffect(serviceId, activePort, selectedIp) {
        reRun()
    }

    val cyan = ObsidianPalette.CatTransfer
    val emerald = ObsidianPalette.CatBattery
    val amber = Color(0xFFFBBF24)
    val rose = ObsidianPalette.CatMedia

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianPalette.Surface,
        titleContentColor = ObsidianPalette.TextPrimary,
        textContentColor = ObsidianPalette.TextPrimary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.HealthAndSafety, contentDescription = null, tint = cyan)
                Text("Connection Doctor", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            if (running && report == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp, color = cyan)
                    Spacer(Modifier.width(12.dp))
                    Text("Testing Wi-Fi, ports, VPN, and live HTTP…")
                }
            } else {
                val rep = report
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (rep != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = (if (rep.overallReachable) emerald else amber).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, (if (rep.overallReachable) emerald else amber).copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (rep.overallReachable) {
                                        "Live HTTP Self-Test Passed (${rep.selfTestLatencyMs}ms)"
                                    } else {
                                        "Action needed before another device can connect"
                                    },
                                    style = DsType.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (rep.overallReachable) emerald else amber
                                )
                                if (rep.testedUrl.isNotBlank()) {
                                    Text(
                                        rep.testedUrl,
                                        style = DsType.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = ObsidianPalette.TextSecondary
                                    )
                                }
                            }
                        }

                        rep.checks.forEach { check ->
                            val tint = when {
                                check.passed -> emerald
                                check.isWarningOnly -> amber
                                else -> rose
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianPalette.Background,
                                border = BorderStroke(1.dp, ObsidianPalette.Border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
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
                                        Text(check.title, style = DsType.titleSmall, color = ObsidianPalette.TextPrimary)
                                        Text(check.summary, style = DsType.bodySmall, color = tint, fontWeight = FontWeight.Medium)
                                        Text(check.detail, style = DsType.labelSmall, color = ObsidianPalette.TextSecondary)
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = ObsidianPalette.Border)
                        Text(
                            "Test from another device",
                            style = DsType.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cyan
                        )
                        rep.otherDeviceSteps.forEach { step ->
                            Text(step, style = DsType.bodySmall, color = ObsidianPalette.TextPrimary)
                        }

                        HorizontalDivider(color = ObsidianPalette.Border)
                        Text(
                            "Common reasons links fail on some networks",
                            style = DsType.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ObsidianPalette.TextPrimary
                        )
                        rep.commonCauses.forEach { cause ->
                            Text("• $cause", style = DsType.labelSmall, color = ObsidianPalette.TextSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    runCatching { context.startActivity(LanServerRegistry.buildHotspotSettingsIntent()) }
                }) {
                    Text("Use phone hotspot", color = emerald)
                }
                TextButton(onClick = onOpenSleepGuide) {
                    Text("Sleep guide")
                }
                Button(
                    onClick = { reRun() },
                    colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = ObsidianPalette.Background)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Re-test")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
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
    val cyan = ObsidianPalette.CatTransfer
    val emerald = ObsidianPalette.CatBattery

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianPalette.Surface,
        titleContentColor = ObsidianPalette.TextPrimary,
        textContentColor = ObsidianPalette.TextPrimary,
        title = { Text("Keep Wi-Fi Server Awake", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    if (batteryExempt) {
                        "Battery optimization is already disabled for A2Z DroidHub. Wi-Fi Lock and Wake Lock remain active while a server is running."
                    } else {
                        "Android OEMs often kill background HTTP servers 30–60 seconds after your screen turns off. Allow unrestricted battery usage so transfers finish cleanly."
                    },
                    style = DsType.bodySmall,
                    color = if (batteryExempt) emerald else ObsidianPalette.TextSecondary
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianPalette.Background,
                    border = BorderStroke(1.dp, ObsidianPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Quick OEM Settings Guide", style = DsType.titleSmall, color = cyan)
                        Text("• Samsung (One UI): App Info → Battery → Unrestricted.", style = DsType.labelSmall, color = ObsidianPalette.TextSecondary)
                        Text("• Xiaomi / POCO / Redmi: App Info → Battery saver → No restrictions + enable Autostart.", style = DsType.labelSmall, color = ObsidianPalette.TextSecondary)
                        Text("• Realme / Oppo / OnePlus: App Info → Battery usage → Allow background activity.", style = DsType.labelSmall, color = ObsidianPalette.TextSecondary)
                        Text("• Vivo / iQOO: App Info → Battery → High background power consumption.", style = DsType.labelSmall, color = ObsidianPalette.TextSecondary)
                        Text("• Pixel / Stock Android: App Info → App battery usage → Allow background usage → Unrestricted.", style = DsType.labelSmall, color = ObsidianPalette.TextSecondary)
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpenAppInfo) {
                    Text("Open App Info")
                }
                if (!batteryExempt) {
                    Button(
                        onClick = onRequestIgnoreBatteryOpt,
                        colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = ObsidianPalette.Background)
                    ) {
                        Text("Disable Optimization")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
