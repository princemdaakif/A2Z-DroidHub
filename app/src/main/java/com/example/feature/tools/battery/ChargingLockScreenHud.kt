package com.example.feature.tools.battery

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val HudBgTop = Color(0xFF060B18)
private val HudBgBottom = Color(0xFF0A1429)
private val HudCard = Color(0xFF0F1C36)
private val HudCardBorder = Color(0xFF1F335C)
private val HudEmerald = Color(0xFF10B981)
private val HudCyan = Color(0xFF38BDF8)
private val HudCobalt = Color(0xFF3B82F6)
private val HudAmber = Color(0xFFF59E0B)
private val HudRed = Color(0xFFEF4444)
private val HudTextPrimary = Color(0xFFF8FAFC)
private val HudTextSecondary = Color(0xFF94A3B8)

/**
 * Ultra-professional dark cobalt & emerald lock-screen charging cockpit used for both:
 * 1) Live charging HUD on the lock screen (wattage, temp, current, voltage, ETA to Full & Target)
 * 2) Full-screen Target % Alarm when battery hits the selected limit (sound + vibration active)
 */
@Composable
fun ChargingLockScreenHudContent(
    snapshot: LiveChargingSnapshot,
    targetPct: Int,
    alarmEnabled: Boolean,
    vibrateEnabled: Boolean,
    rootHoldActive: Boolean,
    alarmMode: Boolean,
    peakWatts: Float,
    peakTempC: Float,
    elapsedChargingMs: Long = 0L,
    onSelectTargetPct: (Int) -> Unit,
    onStopAlarm: () -> Unit,
    onSnooze: (Int) -> Unit,
    onOpenChargeGuard: () -> Unit,
    onDisableHudForever: () -> Unit,
    onClose: () -> Unit,
    onStopForThisCharger: () -> Unit = onClose
) {
    var showStopOptionsDialog by remember { mutableStateOf(false) }

    val accent = when {
        alarmMode -> HudAmber
        snapshot.isHot -> HudRed
        rootHoldActive -> HudCyan
        else -> HudEmerald
    }

    val infinite = rememberInfiniteTransition(label = "hud_pulse")
    val pulse by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (alarmMode) 850 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(HudBgTop, HudBgBottom)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("charging_lock_hud_root"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Header with Speed Badge + Top-Side Stop Button (This Charger vs Permanent Disable)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (alarmMode) Icons.Rounded.NotificationsActive else Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when {
                                alarmMode -> "LIMIT REACHED • $targetPct%"
                                rootHoldActive -> "HARDWARE HOLD • $targetPct%"
                                else -> snapshot.speedLabel.uppercase()
                            },
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            maxLines = 1
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = { showStopOptionsDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        color = HudRed.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, HudRed.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("hud_top_stop_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.StopCircle,
                                contentDescription = "Stop charging screen",
                                tint = HudRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Stop",
                                color = HudTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("hud_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Minimize charging screen",
                            tint = HudTextSecondary
                        )
                    }
                }
            }

            // Hero Circular Arc Gauge
            Box(
                modifier = Modifier
                    .size(228.dp)
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 18.dp.toPx()
                    val inset = strokeWidth / 2f + 10.dp.toPx()
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)

                    // Outer soft pulse halo
                    drawCircle(
                        color = accent.copy(alpha = 0.10f * pulse),
                        radius = size.minDimension / 2f
                    )

                    // Track
                    drawArc(
                        color = HudCardBorder,
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )

                    // Progress arc
                    val sweep = (snapshot.levelPct.coerceIn(0, 100) / 100f) * 270f
                    drawArc(
                        brush = Brush.sweepGradient(
                            colorStops = arrayOf(
                                0.0f to HudCobalt,
                                0.5f to accent,
                                1.0f to HudCyan
                            )
                        ),
                        startAngle = 135f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )

                    // Target % tick marker (e.g. 80%)
                    val targetAngleDeg = 135f + (targetPct.coerceIn(1, 100) / 100f) * 270f
                    val rad = targetAngleDeg * (PI / 180.0)
                    val radius = arcSize.width / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val markerInner = Offset(
                        (center.x + (radius - strokeWidth * 0.85f) * cos(rad)).toFloat(),
                        (center.y + (radius - strokeWidth * 0.85f) * sin(rad)).toFloat()
                    )
                    val markerOuter = Offset(
                        (center.x + (radius + strokeWidth * 0.85f) * cos(rad)).toFloat(),
                        (center.y + (radius + strokeWidth * 0.85f) * sin(rad)).toFloat()
                    )
                    drawLine(
                        color = HudAmber,
                        start = markerInner,
                        end = markerOuter,
                        strokeWidth = 3.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${snapshot.levelPct}%",
                        color = HudTextPrimary,
                        fontSize = 52.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-1).sp
                    )
                    Text(
                        text = ChargingTelemetryFormatter.formatWatts(snapshot.powerWatts),
                        color = accent,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (alarmMode) "Unplug charger now" else snapshot.plugTypeLabel,
                        color = HudTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Alarm Banner if active
            if (alarmMode) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = HudAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, HudAmber.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Vibration,
                            contentDescription = null,
                            tint = HudAmber,
                            modifier = Modifier.size(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Charge Guard Alarm Active ($targetPct%)",
                                color = HudTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Alarm sound${if (vibrateEnabled) " & vibration" else ""} repeats every 30s until unplugged.",
                                color = HudTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Triple Time Strip: Charging Time Elapsed + Time Left to Full + To Target %
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudEtaCard(
                    title = "CHARGING",
                    value = ChargingTelemetryFormatter.formatElapsedDuration(elapsedChargingMs),
                    subtitle = "Session time",
                    icon = Icons.Rounded.Timer,
                    tint = HudEmerald,
                    modifier = Modifier.weight(1f)
                )
                HudEtaCard(
                    title = "TIME LEFT",
                    value = ChargingTelemetryFormatter.formatEtaMinutes(snapshot.etaToFullMinutes),
                    subtitle = "To 100%",
                    icon = Icons.Rounded.BatteryChargingFull,
                    tint = HudCyan,
                    modifier = Modifier.weight(1f)
                )
                HudEtaCard(
                    title = "TO $targetPct%",
                    value = if (snapshot.levelPct >= targetPct) "Done" else ChargingTelemetryFormatter.formatEtaMinutes(snapshot.etaToTargetMinutes),
                    subtitle = if (rootHoldActive) "Hold" else if (alarmEnabled) "Alarm on" else "Target",
                    icon = Icons.Rounded.Shield,
                    tint = if (snapshot.levelPct >= targetPct) HudAmber else HudEmerald,
                    modifier = Modifier.weight(1f)
                )
            }

            // 4-tile Live Telemetry Grid (Speed, Temp, Current, Voltage)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HudMetricTile(
                    label = "Power",
                    value = ChargingTelemetryFormatter.formatWatts(snapshot.powerWatts),
                    sub = if (peakWatts > 0.5f) "Peak ${ChargingTelemetryFormatter.formatWatts(peakWatts)}" else snapshot.plugTypeLabel,
                    icon = Icons.Rounded.Speed,
                    tint = accent,
                    modifier = Modifier.weight(1f)
                )
                HudMetricTile(
                    label = "Temp",
                    value = ChargingTelemetryFormatter.formatTempC(snapshot.temperatureC),
                    sub = "${snapshot.thermalLabel}${if (peakTempC > 0f) " · Pk ${ChargingTelemetryFormatter.formatTempC(peakTempC)}" else ""}",
                    icon = Icons.Rounded.Thermostat,
                    tint = if (snapshot.isHot) HudRed else HudEmerald,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HudMetricTile(
                    label = "Current",
                    value = ChargingTelemetryFormatter.formatCurrentMa(snapshot.currentMa),
                    sub = if (snapshot.currentMa >= 0) "Charging flow" else "Net flow",
                    icon = Icons.Rounded.Bolt,
                    tint = HudCobalt,
                    modifier = Modifier.weight(1f)
                )
                HudMetricTile(
                    label = "Voltage",
                    value = ChargingTelemetryFormatter.formatVolts(snapshot.voltageMv),
                    sub = "Health: ${snapshot.healthLabel}",
                    icon = Icons.Rounded.ElectricalServices,
                    tint = HudCyan,
                    modifier = Modifier.weight(1f)
                )
            }

            // Interactive Target Guard Selector
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = HudCard,
                border = BorderStroke(1.dp, HudCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = HudAmber, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Charge Limit Alert",
                                color = HudTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = if (rootHoldActive) "Auto hold at $targetPct%" else "Alarm at $targetPct%",
                            color = HudAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(75, 80, 85, 90, 95, 100).forEach { pct ->
                            val selected = targetPct == pct
                            Surface(
                                onClick = { onSelectTargetPct(pct) },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) HudAmber.copy(alpha = 0.22f) else HudBgBottom,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) HudAmber else HudCardBorder
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("hud_target_$pct")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$pct%",
                                        color = if (selected) HudAmber else HudTextSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = if (rootHoldActive) {
                            "Verified root node holds charging at $targetPct% and resumes automatically."
                        } else {
                            "Standard Android cannot cut USB power directly without root. Alarm sound & vibration trigger automatically at $targetPct%."
                        },
                        color = HudTextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            // Action Buttons
            if (alarmMode) {
                Button(
                    onClick = onStopAlarm,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HudEmerald,
                        contentColor = Color(0xFF042F2E)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("hud_stop_alarm_btn")
                ) {
                    Text("Stop Alarm", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSnooze(5) },
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, HudCardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("hud_snooze_5_btn")
                    ) {
                        Icon(Icons.Rounded.Snooze, contentDescription = null, tint = HudTextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Snooze 5m", color = HudTextPrimary)
                    }
                    OutlinedButton(
                        onClick = { onSnooze(10) },
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, HudCardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("hud_snooze_10_btn")
                    ) {
                        Text("Snooze 10m", color = HudTextPrimary)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDisableHudForever,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, HudCardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("hud_disable_btn")
                    ) {
                        Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = HudTextSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Disable HUD", color = HudTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = onOpenChargeGuard,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HudEmerald,
                            contentColor = Color(0xFF042F2E)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("hud_open_guard_btn")
                    ) {
                        Text("Charge Guard", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }

            Text(
                text = "Top Stop hides for this charger only (shows again next plug-in) or disables permanently.",
                color = HudTextSecondary.copy(alpha = 0.72f),
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
        }
    }

    if (showStopOptionsDialog) {
        AlertDialog(
            onDismissRequest = { showStopOptionsDialog = false },
            containerColor = HudCard,
            titleContentColor = HudTextPrimary,
            textContentColor = HudTextSecondary,
            title = {
                Text(
                    text = "Stop charging screen?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Choose whether to stop only for this charger session or disable it permanently.",
                        fontSize = 13.sp,
                        color = HudTextSecondary
                    )
                    Button(
                        onClick = {
                            showStopOptionsDialog = false
                            onStopForThisCharger()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HudEmerald,
                            contentColor = Color(0xFF042F2E)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("hud_stop_this_session_btn")
                    ) {
                        Text(
                            text = "Stop for this charger only",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showStopOptionsDialog = false
                            onDisableHudForever()
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, HudRed.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("hud_stop_permanent_btn")
                    ) {
                        Text(
                            text = "Disable permanently",
                            color = HudRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { showStopOptionsDialog = false },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("hud_stop_cancel_btn")
                ) {
                    Text("Cancel", color = HudTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun HudEtaCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = HudCard,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
                Text(
                    text = title,
                    color = HudTextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                color = HudTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = tint,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HudMetricTile(
    label: String,
    value: String,
    sub: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = HudCard,
        border = BorderStroke(1.dp, HudCardBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    color = HudTextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
                Text(
                    text = value,
                    color = HudTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = sub,
                    color = HudTextSecondary.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
