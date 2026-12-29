package com.example.feature.vpn

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.CleanCard
import com.example.core.ui.DsType

@Composable
fun VpnHeroStatusCard(
    state: VpnUiState,
    onPrimaryToggle: () -> Unit,
    onFastestConnect: () -> Unit,
    onCheckPublicIp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = state.stage == VpnConnectionStage.CONNECTED
    val isConnecting = state.stage == VpnConnectionStage.CONNECTING || state.stage == VpnConnectionStage.PREPARING
    val isDisconnecting = state.stage == VpnConnectionStage.DISCONNECTING

    val accentColor by animateColorAsState(
        targetValue = when {
            isConnected -> Color(0xFF10B981)
            isConnecting -> Color(0xFF38BDF8)
            state.stage == VpnConnectionStage.ERROR -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "vpn_hero_accent"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "vpn_radar")
    val radarPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 1100 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_phase"
    )

    val current = state.activeServer

    CleanCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        // Top Header Row: Animated Radar Orb + Status + Country
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier.size(64.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(64.dp)) {
                    val radius = size.minDimension / 2f
                    if (isConnected || isConnecting) {
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - radarPhase) * 0.35f),
                            radius = radius * (0.55f + radarPhase * 0.45f),
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.28f),
                                accentColor.copy(alpha = 0.08f)
                            )
                        ),
                        radius = radius * 0.78f
                    )
                }
                Text(
                    text = current?.flagEmoji ?: "🌐",
                    fontSize = 26.sp
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accentColor.copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                            )
                            Text(
                                text = when (state.stage) {
                                    VpnConnectionStage.CONNECTED -> "PROTECTED"
                                    VpnConnectionStage.CONNECTING, VpnConnectionStage.PREPARING -> "CONNECTING"
                                    VpnConnectionStage.DISCONNECTING -> "STOPPING"
                                    VpnConnectionStage.ERROR -> "RETRY"
                                    VpnConnectionStage.DISCONNECTED -> "READY"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp
                                ),
                                color = accentColor
                            )
                        }
                    }

                    if (isConnected) {
                        Text(
                            text = VpnCountryUtils.formatDuration(state.elapsedMs),
                            style = DsType.monoLabel.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = current?.displayCountry ?: "Select any country",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val metaLine = if (current != null) {
                    val pingStr = if (current.effectivePingMs < 999) "${current.effectivePingMs} ms" else "—"
                    "${current.ip} · ${current.proto}:${current.port} · $pingStr"
                } else {
                    "No registration · Free OpenVPN relay"
                }
                Text(
                    text = metaLine,
                    style = DsType.monoLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Live Telemetry Strip when Connected
        AnimatedVisibility(visible = isConnected) {
            Column {
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TelemetryStat("Download", VpnCountryUtils.formatSpeed(state.traffic.rxBytesPerSec))
                        TelemetryStat("Upload", VpnCountryUtils.formatSpeed(state.traffic.txBytesPerSec))
                        TelemetryStat(
                            "Total Data",
                            VpnCountryUtils.formatBytes(state.traffic.rxBytes + state.traffic.txBytes)
                        )
                    }
                }
            }
        }

        // Live Public Exit IP Verification Row
        Spacer(Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !state.isCheckingIp) { onCheckPublicIp() }
                .testTag("vpn_check_ip_row")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isConnected) Icons.Rounded.CheckCircle else Icons.Rounded.Public,
                    contentDescription = "Check public IP",
                    tint = if (isConnected) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                val ipText = when {
                    state.isCheckingIp -> "Verifying public exit IP & location…"
                    state.publicIpInfo != null -> {
                        val info = state.publicIpInfo
                        val loc = listOf(info.city, info.country).filter { it.isNotBlank() }.joinToString(", ")
                        "${info.flagEmoji} ${info.ip}" + if (loc.isNotBlank()) " · $loc" else ""
                    }
                    isConnected -> "Tap to verify masked VPN IP & country"
                    else -> "Tap to check current public IP"
                }
                Text(
                    text = ipText,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state.isCheckingIp) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh IP check",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Primary Tactile Connect / Disconnect + Fastest Quick Action
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onPrimaryToggle,
                enabled = !isDisconnecting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("vpn_primary_connect_btn")
            ) {
                AnimatedContent(
                    targetState = state.stage,
                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                    label = "vpn_btn_label"
                ) { stage ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (stage == VpnConnectionStage.CONNECTING || stage == VpnConnectionStage.PREPARING || stage == VpnConnectionStage.DISCONNECTING) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.2.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (stage == VpnConnectionStage.CONNECTED) {
                                    Icons.Rounded.PowerSettingsNew
                                } else {
                                    Icons.Rounded.Shield
                                },
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = when (stage) {
                                VpnConnectionStage.CONNECTED -> "Disconnect VPN"
                                VpnConnectionStage.PREPARING, VpnConnectionStage.CONNECTING -> "Connecting… (Tap to cancel)"
                                VpnConnectionStage.DISCONNECTING -> "Disconnecting…"
                                VpnConnectionStage.DISCONNECTED, VpnConnectionStage.ERROR -> "Connect Now"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }

            if (!isConnected && !isConnecting) {
                FilledTonalButton(
                    onClick = onFastestConnect,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("vpn_fastest_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = "Connect fastest country",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Fastest",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = DsType.mono.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun VpnQuickControlsCard(
    notificationToggleEnabled: Boolean,
    autoFailoverEnabled: Boolean,
    autoReconnectEnabled: Boolean,
    onToggleNotification: (Boolean) -> Unit,
    onToggleAutoFailover: (Boolean) -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onAddQuickTile: () -> Unit,
    modifier: Modifier = Modifier
) {
    CleanCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Text(
            text = "Direct Shade & Tile Controls",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Connect, disconnect or switch countries directly from the notification bar without opening the app.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Notification Bar Quick Toggle",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Pinned silent toggle with Connect & Next Country buttons",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = notificationToggleEnabled,
                onCheckedChange = onToggleNotification,
                modifier = Modifier.testTag("vpn_notification_toggle_switch")
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onAddQuickTile,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("vpn_add_qs_tile_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DashboardCustomize,
                    contentDescription = "Add Quick Settings tile",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Add Quick Settings Tile",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Auto-Failover Next Server",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Automatically try backup node if a relay times out",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = autoFailoverEnabled,
                onCheckedChange = onToggleAutoFailover,
                modifier = Modifier.testTag("vpn_auto_failover_switch")
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Autorenew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Auto-Reconnect on Switch",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Keep tunnel alive across Wi-Fi ↔ mobile drops",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = autoReconnectEnabled,
                onCheckedChange = onToggleAutoReconnect,
                modifier = Modifier.testTag("vpn_auto_reconnect_switch")
            )
        }
    }
}
