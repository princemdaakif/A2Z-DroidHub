package com.example.feature.vpn

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.CleanCard
import com.example.core.ui.DsType

/**
 * Clean, uncluttered TurboVPN-style centered one-tap connect orb with live pulsing rings,
 * crisp high-contrast states, rotating connect arc, status headline, and live telemetry.
 */
@Composable
fun VpnTurboConnectOrbSection(
    state: VpnUiState,
    onPrimaryToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = state.stage == VpnConnectionStage.CONNECTED
    val isConnecting = state.stage == VpnConnectionStage.CONNECTING || state.stage == VpnConnectionStage.PREPARING
    val isDisconnecting = state.stage == VpnConnectionStage.DISCONNECTING
    val isError = state.stage == VpnConnectionStage.ERROR

    val primaryColor by animateColorAsState(
        targetValue = when {
            isConnected -> Color(0xFF10B981)
            isConnecting -> Color(0xFF0EA5E9)
            isError -> Color(0xFFEF4444)
            else -> Color(0xFF4F46E5)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "vpn_orb_primary"
    )

    val secondaryColor by animateColorAsState(
        targetValue = when {
            isConnected -> Color(0xFF059669)
            isConnecting -> Color(0xFF0284C7)
            isError -> Color(0xFFDC2626)
            else -> Color(0xFF2563EB)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "vpn_orb_secondary"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "vpn_orb_scale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "vpn_orb_pulse")
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isConnecting) 1200 else 2400,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_phase"
    )
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Large centered One-Tap Connect Orb
        Box(
            modifier = Modifier.size(236.dp),
            contentAlignment = Alignment.Center
        ) {
            // Outer animated pulse rings & rotating progress arc
            Canvas(modifier = Modifier.size(236.dp)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxRadius = size.minDimension / 2f

                // Soft ambient halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = if (isConnected || isConnecting) 0.24f else 0.14f),
                            primaryColor.copy(alpha = 0f)
                        ),
                        center = center,
                        radius = maxRadius
                    ),
                    radius = maxRadius,
                    center = center
                )

                // Expanding sonar ring when active/connecting
                if (isConnected || isConnecting) {
                    val ringRadius = maxRadius * (0.64f + pulsePhase * 0.34f)
                    drawCircle(
                        color = primaryColor.copy(alpha = (1f - pulsePhase) * 0.42f),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                    val secondPhase = (pulsePhase + 0.5f) % 1f
                    drawCircle(
                        color = primaryColor.copy(alpha = (1f - secondPhase) * 0.28f),
                        radius = maxRadius * (0.64f + secondPhase * 0.34f),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                } else {
                    // Subtle resting ring
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.22f),
                        radius = maxRadius * 0.78f,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }

                // Smooth spinning arc while connecting/stopping
                if (isConnecting || isDisconnecting) {
                    val arcSize = maxRadius * 1.48f
                    drawArc(
                        color = primaryColor,
                        startAngle = sweepAngle,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(center.x - arcSize / 2f, center.y - arcSize / 2f),
                        size = Size(arcSize, arcSize),
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Inner tactile circular button
            Box(
                modifier = Modifier
                    .scale(pressScale)
                    .size(152.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(colors = listOf(primaryColor, secondaryColor))
                    )
                    .border(
                        width = 3.dp,
                        color = Color.White.copy(alpha = 0.22f),
                        shape = CircleShape
                    )
                    .clickable(
                        enabled = !isDisconnecting,
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onPrimaryToggle
                    )
                    .testTag("vpn_primary_connect_btn"),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = state.stage,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "orb_inner_state"
                ) { stage ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (stage) {
                            VpnConnectionStage.CONNECTED -> {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = "Disconnect VPN",
                                    tint = Color.White,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = "PROTECTED",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.sp
                                    ),
                                    color = Color.White
                                )
                            }

                            VpnConnectionStage.PREPARING,
                            VpnConnectionStage.CONNECTING,
                            VpnConnectionStage.DISCONNECTING -> {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = "Cancel connection",
                                    tint = Color.White,
                                    modifier = Modifier.size(42.dp)
                                )
                                Text(
                                    text = if (stage == VpnConnectionStage.DISCONNECTING) "STOPPING" else "CANCEL",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.9.sp
                                    ),
                                    color = Color.White.copy(alpha = 0.92f)
                                )
                            }

                            VpnConnectionStage.ERROR -> {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Retry VPN connection",
                                    tint = Color.White,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = "TAP TO RETRY",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.8.sp
                                    ),
                                    color = Color.White
                                )
                            }

                            VpnConnectionStage.DISCONNECTED -> {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = "Connect VPN",
                                    tint = Color.White,
                                    modifier = Modifier.size(46.dp)
                                )
                                Text(
                                    text = "CONNECT",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.2.sp
                                    ),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Crisp status title
        Text(
            text = when (state.stage) {
                VpnConnectionStage.CONNECTED -> "Connection Protected"
                VpnConnectionStage.PREPARING, VpnConnectionStage.CONNECTING -> "Connecting…"
                VpnConnectionStage.DISCONNECTING -> "Disconnecting…"
                VpnConnectionStage.ERROR -> "Couldn't Connect"
                VpnConnectionStage.DISCONNECTED -> "Tap to Connect"
            },
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(4.dp))

        // Subtitle: live timer when connected, smooth auto-failover hint while connecting, or clean reassurance when idle
        val subtitleText = when {
            isConnected -> VpnCountryUtils.formatDuration(state.elapsedMs)
            isConnecting -> state.statusHint ?: "Securing fastest live relay…"
            isDisconnecting -> "Closing encrypted tunnel…"
            isError -> "Tap orb to auto-try the fastest live server"
            state.isRefreshing -> "Updating fresh server list…"
            else -> "One-tap encrypted tunnel · Auto-updated relays"
        }
        Text(
            text = subtitleText,
            style = if (isConnected) {
                DsType.mono.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = if (isConnected) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 24.dp)
        )

        // Compact Live Speed Strip when Connected
        AnimatedVisibility(
            visible = isConnected,
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpeedPillStat(
                        icon = Icons.Rounded.ArrowDownward,
                        tint = Color(0xFF10B981),
                        label = "Download",
                        value = VpnCountryUtils.formatSpeed(state.traffic.rxBytesPerSec)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    )
                    SpeedPillStat(
                        icon = Icons.Rounded.ArrowUpward,
                        tint = Color(0xFF38BDF8),
                        label = "Upload",
                        value = VpnCountryUtils.formatSpeed(state.traffic.txBytesPerSec)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    )
                    SpeedPillStat(
                        icon = Icons.Rounded.Shield,
                        tint = MaterialTheme.colorScheme.primary,
                        label = "Data",
                        value = VpnCountryUtils.formatBytes(state.traffic.rxBytes + state.traffic.txBytes)
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedPillStat(
    icon: ImageVector,
    tint: Color,
    label: String,
    value: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = value,
            style = DsType.mono.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Compact TurboVPN-style top IP status pill + settings button.
 */
@Composable
fun VpnTopUtilityBar(
    state: VpnUiState,
    onCheckPublicIp: () -> Unit,
    onOpenOptions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = state.stage == VpnConnectionStage.CONNECTED
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(CircleShape)
                .clickable(enabled = !state.isCheckingIp, onClick = onCheckPublicIp)
                .testTag("vpn_check_ip_row")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isConnected) Icons.Rounded.CheckCircle else Icons.Rounded.Public,
                    contentDescription = "Verify public IP",
                    tint = if (isConnected) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                val ipText = when {
                    state.isCheckingIp -> "Checking IP…"
                    state.publicIpInfo != null -> {
                        val info = state.publicIpInfo
                        "${info.flagEmoji} ${info.ip}" + if (info.city.isNotBlank()) " · ${info.city}" else ""
                    }
                    isConnected -> "Protected · Tap to check IP"
                    else -> "Tap to check current IP"
                }
                Text(
                    text = ipText,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state.isCheckingIp) {
                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh IP",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onOpenOptions)
                .testTag("vpn_options_btn")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "VPN settings and tools",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

/**
 * Clean bottom location selector pill inspired by TurboVPN.
 */
@Composable
fun VpnSelectedCountryCard(
    server: VpnServer?,
    countryCount: Int,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pingMs = server?.effectivePingMs ?: 999
    val pingColor = when {
        pingMs <= 90 -> Color(0xFF10B981)
        pingMs <= 200 -> Color(0xFFF59E0B)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    CleanCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("vpn_country_selector_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isLoading && server == null) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Text(text = server?.flagEmoji ?: "🌍", fontSize = 24.sp)
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = server?.displayCountry ?: if (isLoading) "Loading servers…" else "Choose location",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subText = when {
                    server != null && server.effectivePingMs < 999 ->
                        "${server.effectivePingMs} ms · ${server.proto} · $countryCount countries"
                    server != null ->
                        "${server.proto}:${server.port} · $countryCount countries"
                    else -> "Tap to browse free live relays"
                }
                Text(
                    text = subText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (server != null && server.effectivePingMs < 999) pingColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Change country",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * Secondary VPN controls tucked neatly into an Options ModalBottomSheet so the main view stays clean.
 */
@Composable
fun VpnOptionsSheetContent(
    state: VpnUiState,
    onToggleNotification: (Boolean) -> Unit,
    onToggleAutoFailover: (Boolean) -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onAddQuickTile: () -> Unit,
    onOpenSplitTunnel: () -> Unit,
    onImportOvpn: () -> Unit,
    onProbePing: () -> Unit,
    onRefreshServers: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "VPN Settings & Tools",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )

        OptionSwitchRow(
            icon = Icons.Rounded.Bolt,
            iconTint = Color(0xFF10B981),
            title = "Auto-Failover Next Server",
            subtitle = "Skip slow or rejected relays automatically",
            checked = state.autoFailoverEnabled,
            onCheckedChange = onToggleAutoFailover,
            testTag = "vpn_auto_failover_switch"
        )

        OptionSwitchRow(
            icon = Icons.Rounded.Autorenew,
            iconTint = Color(0xFF38BDF8),
            title = "Auto-Reconnect on Switch",
            subtitle = "Keep tunnel alive across Wi-Fi & mobile drops",
            checked = state.autoReconnectEnabled,
            onCheckedChange = onToggleAutoReconnect,
            testTag = "vpn_auto_reconnect_switch"
        )

        OptionSwitchRow(
            icon = Icons.Rounded.NotificationsActive,
            iconTint = MaterialTheme.colorScheme.primary,
            title = "Notification Bar Quick Toggle",
            subtitle = "Connect & switch countries from the shade",
            checked = state.notificationToggleEnabled,
            onCheckedChange = onToggleNotification,
            testTag = "vpn_notification_toggle_switch"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        OptionActionRow(
            icon = Icons.Rounded.Tune,
            title = "Per-App Split Tunneling",
            subtitle = when (state.splitTunnelMode) {
                VpnSplitTunnelMode.ALL_APPS -> "All apps protected"
                VpnSplitTunnelMode.BYPASS_SELECTED -> "${state.splitTunnelPackages.size} apps bypassed"
                VpnSplitTunnelMode.ONLY_SELECTED -> "Only ${state.splitTunnelPackages.size} apps use VPN"
            },
            onClick = onOpenSplitTunnel,
            testTag = "vpn_split_tunnel_btn"
        )

        OptionActionRow(
            icon = Icons.Rounded.FileUpload,
            title = "Import .ovpn Profile",
            subtitle = "Use your own OpenVPN config file",
            onClick = onImportOvpn,
            testTag = "vpn_import_ovpn_btn"
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onProbePing,
                enabled = !state.isProbingPing,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("vpn_ping_test_btn")
            ) {
                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.isProbingPing) "Testing…" else "Test Ping")
            }
            FilledTonalButton(
                onClick = onRefreshServers,
                enabled = !state.isRefreshing,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("vpn_refresh_servers_btn")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.isRefreshing) "Updating…" else "Update List")
            }
        }

        FilledTonalButton(
            onClick = onAddQuickTile,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("vpn_add_qs_tile_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.DashboardCustomize,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Add Quick Settings Tile")
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun OptionSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun OptionActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
