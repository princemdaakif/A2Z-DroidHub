package com.example.feature.home.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.MainActivity
import com.example.feature.downloader.QuickDownloadActivity
import com.example.feature.home.formatBytes

private fun launchHubRoute(context: Context, route: String): Action {
    val intent = Intent(context, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_START_ROUTE, route)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    return actionStartActivity(intent)
}

private fun launchQuickPasteAction(context: Context): Action {
    val intent = Intent(context, QuickDownloadActivity::class.java).apply {
        putExtra(QuickDownloadActivity.EXTRA_AUTO_PASTE_CLIPBOARD, true)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    return actionStartActivity(intent)
}

@Composable
private fun ExtendedChip(
    label: String,
    bg: ColorProvider,
    fg: ColorProvider,
    action: Action,
    modifier: GlanceModifier = GlanceModifier
) {
    Box(
        modifier = modifier
            .cornerRadius(10.dp)
            .background(bg)
            .clickable(action)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        )
    }
}

@Composable
private fun ExtendedProgressBar(
    fraction: Float,
    fillColor: ColorProvider,
    trackColor: ColorProvider
) {
    val steps = 10
    val filled = (fraction.coerceIn(0f, 1f) * steps).toInt().coerceIn(0, steps)
    Row(modifier = GlanceModifier.fillMaxWidth().height(6.dp)) {
        for (i in 0 until steps) {
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height(6.dp)
                    .cornerRadius(3.dp)
                    .background(if (i < filled) fillColor else trackColor)
            ) {}
            if (i < steps - 1) Spacer(GlanceModifier.width(2.dp))
        }
    }
}

@Composable
internal fun UsefulToolsWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    snapshot: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    val tools = snapshot.usefulTools
    val maxShow = when (tier) {
        WidgetSizeTier.SMALL -> 3
        WidgetSizeTier.MEDIUM -> 6
        WidgetSizeTier.LARGE -> 9
    }
    val visible = tools.take(maxShow)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "USEFUL TOOLS",
                style = TextStyle(color = secondary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                modifier = GlanceModifier.defaultWeight()
            )
            if (tier != WidgetSizeTier.SMALL) {
                ExtendedChip("Edit", chipBg, accent, launchHubRoute(context, "dashboard"))
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        if (visible.isEmpty()) {
            Text(
                text = "Open Home to pin your top 9 tools",
                style = TextStyle(color = primary, fontSize = 12.sp)
            )
        } else if (tier == WidgetSizeTier.SMALL) {
            visible.forEachIndexed { idx, item ->
                ExtendedChip(
                    label = item.label,
                    bg = chipBg,
                    fg = primary,
                    action = launchHubRoute(context, item.route),
                    modifier = GlanceModifier.fillMaxWidth()
                )
                if (idx < visible.lastIndex) Spacer(GlanceModifier.height(4.dp))
            }
        } else {
            val cols = 3
            val rows = visible.chunked(cols)
            rows.forEachIndexed { rIdx, rowItems ->
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    for (c in 0 until cols) {
                        val item = rowItems.getOrNull(c)
                        if (item != null) {
                            ExtendedChip(
                                label = item.label,
                                bg = chipBg,
                                fg = primary,
                                action = launchHubRoute(context, item.route),
                                modifier = GlanceModifier.defaultWeight()
                            )
                        } else {
                            Spacer(GlanceModifier.defaultWeight())
                        }
                        if (c < cols - 1) Spacer(GlanceModifier.width(5.dp))
                    }
                }
                if (rIdx < rows.lastIndex) Spacer(GlanceModifier.height(5.dp))
            }
        }
    }
}

@Composable
internal fun ChargeGuardWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    snapshot: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    val guardBadge = if (snapshot.chargeGuardEnabled) "${snapshot.chargeGuardTargetPct}% ON" else "OFF"
    val badgeFg = if (snapshot.chargeGuardEnabled) ColorProvider(Color(0xFF34D399)) else secondary
    val tempLabel = if (snapshot.batteryTempC > 0f) String.format("%.1f°C", snapshot.batteryTempC) else "N/A"
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CHARGE GUARD",
                style = TextStyle(color = secondary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                modifier = GlanceModifier.defaultWeight()
            )
            Box(
                modifier = GlanceModifier
                    .cornerRadius(8.dp)
                    .background(chipBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = guardBadge,
                    style = TextStyle(color = badgeFg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                )
            }
        }
        Spacer(GlanceModifier.height(4.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = "${snapshot.batteryPct}%",
                style = TextStyle(color = primary, fontSize = if (tier == WidgetSizeTier.SMALL) 24.sp else 28.sp, fontWeight = FontWeight.Bold)
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = snapshot.chargeSpeedLabel,
                maxLines = 1,
                style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            )
        }
        Spacer(GlanceModifier.height(4.dp))
        ExtendedProgressBar(
            fraction = snapshot.batteryPct / 100f,
            fillColor = if (snapshot.chargeIsPlugged) ColorProvider(Color(0xFF34D399)) else accent,
            trackColor = chipBg
        )
        Spacer(GlanceModifier.height(5.dp))
        Text(
            text = "${snapshot.chargeWattsLabel} · ${snapshot.chargeCurrentMaLabel} · $tempLabel",
            maxLines = 1,
            style = TextStyle(color = secondary, fontSize = 11.sp)
        )
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(3.dp))
            Text(
                text = if (snapshot.chargeIsPlugged) {
                    "Full: ${snapshot.chargeEtaFullLabel} · ${snapshot.chargeGuardTargetPct}%: ${snapshot.chargeEtaTargetLabel}"
                } else {
                    "Target limit: ${snapshot.chargeGuardTargetPct}% · ${snapshot.batteryTimeEstimate}"
                },
                maxLines = 1,
                style = TextStyle(color = primary, fontSize = 11.sp)
            )
        }
        if (tier == WidgetSizeTier.LARGE) {
            Spacer(GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                ExtendedChip(
                    label = "Open Guard",
                    bg = chipBg,
                    fg = accent,
                    action = launchHubRoute(context, "tool/charge_guard"),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(GlanceModifier.width(6.dp))
                ExtendedChip(
                    label = "Battery Tools",
                    bg = chipBg,
                    fg = primary,
                    action = launchHubRoute(context, "tool/battery_tools"),
                    modifier = GlanceModifier.defaultWeight()
                )
            }
        }
    }
}

@Composable
internal fun VpnDnsWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    snapshot: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    val statusColor = if (snapshot.vpnConnected) ColorProvider(Color(0xFF34D399)) else secondary
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "VPN & DNS",
                style = TextStyle(color = secondary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                modifier = GlanceModifier.defaultWeight()
            )
            Box(
                modifier = GlanceModifier
                    .cornerRadius(8.dp)
                    .background(chipBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = snapshot.vpnStageLabel.uppercase(),
                    style = TextStyle(color = statusColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                )
            }
        }
        Spacer(GlanceModifier.height(5.dp))
        Text(
            text = snapshot.vpnCountryLabel,
            maxLines = 1,
            style = TextStyle(color = primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        )
        Text(
            text = "DNS: ${snapshot.privateDnsHost}",
            maxLines = 1,
            style = TextStyle(color = secondary, fontSize = 11.sp)
        )
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                ExtendedChip(
                    label = if (snapshot.vpnConnected) "Manage VPN" else "Connect VPN",
                    bg = chipBg,
                    fg = accent,
                    action = launchHubRoute(context, "tool/vpn"),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(GlanceModifier.width(6.dp))
                ExtendedChip(
                    label = "Private DNS",
                    bg = chipBg,
                    fg = primary,
                    action = launchHubRoute(context, "tool/private_dns"),
                    modifier = GlanceModifier.defaultWeight()
                )
            }
        }
        if (tier == WidgetSizeTier.LARGE) {
            Spacer(GlanceModifier.height(6.dp))
            Text(
                text = "Network: ${snapshot.networkType} · IP: ${snapshot.localIp}",
                maxLines = 1,
                style = TextStyle(color = secondary, fontSize = 11.sp)
            )
        }
    }
}

@Composable
internal fun DownloaderQueueWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    snapshot: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    val activeCount = snapshot.activeDownloadsCount
    val maxRows = when (tier) {
        WidgetSizeTier.SMALL -> 1
        WidgetSizeTier.MEDIUM -> 2
        WidgetSizeTier.LARGE -> 4
    }
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DOWNLOADER",
                style = TextStyle(color = secondary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                modifier = GlanceModifier.defaultWeight()
            )
            Text(
                text = if (activeCount > 0) "$activeCount active" else "Idle",
                style = TextStyle(
                    color = if (activeCount > 0) accent else secondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Spacer(GlanceModifier.height(5.dp))
        if (snapshot.recentDownloads.isEmpty()) {
            Text(
                text = "No downloads queued yet",
                style = TextStyle(color = primary, fontSize = 12.sp)
            )
            Text(
                text = "Tap Paste to save a link fast",
                style = TextStyle(color = secondary, fontSize = 11.sp)
            )
        } else {
            snapshot.recentDownloads.take(maxRows).forEachIndexed { idx, item ->
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    Row(modifier = GlanceModifier.fillMaxWidth()) {
                        Text(
                            text = item.title,
                            maxLines = 1,
                            style = TextStyle(color = primary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            modifier = GlanceModifier.defaultWeight()
                        )
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = item.statusLabel,
                            maxLines = 1,
                            style = TextStyle(color = accent, fontSize = 10.sp)
                        )
                    }
                    if (item.progressFraction in 0.01f..0.99f) {
                        Spacer(GlanceModifier.height(3.dp))
                        ExtendedProgressBar(item.progressFraction, accent, chipBg)
                    } else if (item.metaLabel.isNotBlank()) {
                        Text(
                            text = item.metaLabel,
                            maxLines = 1,
                            style = TextStyle(color = secondary, fontSize = 10.sp)
                        )
                    }
                }
                if (idx < maxRows - 1 && idx < snapshot.recentDownloads.lastIndex) {
                    Spacer(GlanceModifier.height(4.dp))
                }
            }
        }
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                ExtendedChip(
                    label = "Quick Paste",
                    bg = chipBg,
                    fg = accent,
                    action = launchQuickPasteAction(context),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(GlanceModifier.width(6.dp))
                ExtendedChip(
                    label = "Open Queue",
                    bg = chipBg,
                    fg = primary,
                    action = launchHubRoute(context, "downloader"),
                    modifier = GlanceModifier.defaultWeight()
                )
            }
        }
    }
}

@Composable
internal fun RemoteTransferWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Text(
            text = "REMOTE & TRANSFER",
            style = TextStyle(color = secondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        )
        Spacer(GlanceModifier.height(8.dp))
        if (tier == WidgetSizeTier.SMALL) {
            ExtendedChip(
                label = "TV Remote",
                bg = chipBg,
                fg = accent,
                action = launchHubRoute(context, "tool/tv_remote"),
                modifier = GlanceModifier.fillMaxWidth()
            )
            Spacer(GlanceModifier.height(5.dp))
            ExtendedChip(
                label = "File Transfer",
                bg = chipBg,
                fg = primary,
                action = launchHubRoute(context, "transfer?mode=send"),
                modifier = GlanceModifier.fillMaxWidth()
            )
        } else {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                ExtendedChip(
                    label = "TV Remote",
                    bg = chipBg,
                    fg = accent,
                    action = launchHubRoute(context, "tool/tv_remote"),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(GlanceModifier.width(6.dp))
                ExtendedChip(
                    label = "Send Files",
                    bg = chipBg,
                    fg = primary,
                    action = launchHubRoute(context, "transfer?mode=send"),
                    modifier = GlanceModifier.defaultWeight()
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                ExtendedChip(
                    label = "Receive",
                    bg = chipBg,
                    fg = primary,
                    action = launchHubRoute(context, "transfer?mode=receive"),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(GlanceModifier.width(6.dp))
                ExtendedChip(
                    label = "Clone Phone",
                    bg = chipBg,
                    fg = primary,
                    action = launchHubRoute(context, "transfer?mode=clone"),
                    modifier = GlanceModifier.defaultWeight()
                )
            }
            if (tier == WidgetSizeTier.LARGE) {
                Spacer(GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    ExtendedChip(
                        label = "Transfer Hub",
                        bg = chipBg,
                        fg = accent,
                        action = launchHubRoute(context, "transfer_hub"),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    ExtendedChip(
                        label = "Price Tracker",
                        bg = chipBg,
                        fg = primary,
                        action = launchHubRoute(context, "tool/price_tracker"),
                        modifier = GlanceModifier.defaultWeight()
                    )
                }
            }
        }
    }
}

internal fun formatDownloadMeta(downloaded: Long, total: Long, speedBytesPerSec: Long): String {
    return buildString {
        if (total > 0L) append("${formatBytes(downloaded)} / ${formatBytes(total)}")
        else if (downloaded > 0L) append(formatBytes(downloaded))
        if (speedBytesPerSec > 0L) {
            if (isNotEmpty()) append(" · ")
            append("${formatBytes(speedBytesPerSec)}/s")
        }
    }
}

class UsefulToolsResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_USEFUL_TOOLS)
class ChargeGuardResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_CHARGE_GUARD)
class VpnDnsResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_VPN_DNS)
class DownloaderQueueResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_DOWNLOADER_QUEUE)
class RemoteTransferResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_REMOTE_TRANSFER)

class UsefulToolsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UsefulToolsResponsiveWidget()
}
class ChargeGuardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ChargeGuardResponsiveWidget()
}
class VpnDnsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VpnDnsResponsiveWidget()
}
class DownloaderQueueWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DownloaderQueueResponsiveWidget()
}
class RemoteTransferWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RemoteTransferResponsiveWidget()
}
