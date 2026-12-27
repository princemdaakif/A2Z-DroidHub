package com.example.feature.gaming

import android.app.NotificationManager
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.feature.automation.AutoGlassPalette
import com.example.feature.automation.GlassAppPickerDialog
import com.example.feature.automation.GlassSectionCard
import com.example.feature.automation.GlassToolHeaderCard
import com.example.feature.automation.PermissionOnDemandBanner
import com.example.feature.automation.ShizukuProStatusBanner
import com.example.feature.automation.hasUsageStatsPermission
import com.example.feature.automation.openPermissionSettings
import com.example.feature.automation.rememberInstalledAppsLite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GamingToolScreen(
    toolId: String,
    onOpenToolRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { GamingToolsPrefs.ensureLoaded(context) }
    val state by GamingToolsPrefs.state.collectAsStateWithLifecycle()
    val telemetry by GamingToolsPrefs.telemetry.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AutoGlassPalette.Bg)
    ) {
        when (toolId) {
            "gaming_mode_booster" -> GameModeBoosterUi(state, telemetry, context, onOpenToolRoute)
            "gaming_refresh_locker" -> RefreshRateLockerUi(state, context, onOpenToolRoute)
            "gaming_ping_monitor" -> LivePingMonitorUi(state, telemetry, context)
            "gaming_thermal_guard" -> ThermalOverheatGuardUi(state, telemetry, context)
            "gaming_crosshair_afk" -> CrosshairAndAfkLockUi(state, context)
            "gaming_edge_sidebar" -> InGameEdgeSidebarUi(state, telemetry, context)
        }
    }
}

@Composable
private fun GameModeBoosterUi(
    state: GamingToolsState,
    telemetry: GamingLiveTelemetry,
    context: Context,
    onOpenToolRoute: (String) -> Unit
) {
    val apps = rememberInstalledAppsLite()
    val scope = rememberCoroutineScope()
    var showPicker by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    val hasUsage = hasUsageStatsPermission(context)
    val nm = remember { context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager }
    val hasDnd = nm?.isNotificationPolicyAccessGranted == true

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.SportsEsports,
                title = "Auto Game Mode Booster",
                subtitle = "On game launch: DND, lock brightness, trim background apps & restore on exit.",
                tierBadge = "Free + Pro (Shizuku)",
                checked = state.gameModeEnabled,
                onCheckedChange = { en -> GamingToolsPrefs.update(context) { it.copy(gameModeEnabled = en) } },
                accent = AutoGlassPalette.Indigo,
                testTag = "gaming_mode_booster_toggle"
            )
        }
        if (state.gameModeEnabled && (!hasUsage || !hasDnd)) {
            item {
                PermissionOnDemandBanner(
                    message = if (!hasUsage) "Grant Usage Access to auto-detect when your games launch."
                    else "Grant Do Not Disturb access to block call/chat banners while gaming.",
                    actionLabel = "Grant",
                    onAction = { openPermissionSettings(context, if (!hasUsage) "USAGE_STATS" else "DND") }
                )
            }
        }
        item {
            GlassSectionCard(title = "Game Session Actions (${state.selectedGames.size} games)") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Enable Do Not Disturb", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.gameDndEnabled, onCheckedChange = { v -> GamingToolsPrefs.update(context) { it.copy(gameDndEnabled = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Lock Brightness (${state.gameBrightnessPct}%)", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.gameLockBrightness, onCheckedChange = { v -> GamingToolsPrefs.update(context) { it.copy(gameLockBrightness = v) } })
                }
                if (state.gameLockBrightness) {
                    Slider(
                        value = state.gameBrightnessPct.toFloat(),
                        onValueChange = { v -> GamingToolsPrefs.update(context) { it.copy(gameBrightnessPct = v.toInt()) } },
                        valueRange = 20f..100f
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Trim Background Apps", color = AutoGlassPalette.TextPrimary)
                        Text("Pro (Shizuku) — clears background RAM cleanly", color = AutoGlassPalette.TextSecondary, fontSize = 11.5.sp)
                    }
                    Switch(checked = state.gameTrimRamPro, onCheckedChange = { v -> GamingToolsPrefs.update(context) { it.copy(gameTrimRamPro = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Restore original settings on exit", color = AutoGlassPalette.Cyan, modifier = Modifier.weight(1f))
                    Switch(checked = state.gameRestoreOnExit, onCheckedChange = { v -> GamingToolsPrefs.update(context) { it.copy(gameRestoreOnExit = v) } })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.weight(1f)) {
                        Text("Pick Games (${state.selectedGames.size})", color = AutoGlassPalette.Cyan)
                    }
                    Button(
                        onClick = { scope.launch { feedback = GamingToolsActions.boostGameSessionNow(context) } },
                        modifier = Modifier.weight(1f).testTag("game_boost_now_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Boost Now")
                    }
                }
                if (feedback.isNotBlank() || telemetry.lastActionNote.isNotBlank()) {
                    Text(feedback.ifBlank { telemetry.lastActionNote }, color = AutoGlassPalette.Emerald, fontSize = 12.sp)
                }
            }
        }
        if (state.gameTrimRamPro) {
            item { ShizukuProStatusBanner { onOpenToolRoute("tool/shizuku_pro_tools") } }
        }
    }

    if (showPicker) {
        GlassAppPickerDialog(
            title = "Select Games to Boost",
            apps = apps,
            selectedPackages = state.selectedGames,
            multiSelect = true,
            onDismiss = { showPicker = false },
            onToggleMulti = { app, add ->
                GamingToolsPrefs.update(context) { s ->
                    s.copy(selectedGames = if (add) s.selectedGames + app.packageName else s.selectedGames - app.packageName)
                }
            }
        )
    }
}

@Composable
private fun RefreshRateLockerUi(
    state: GamingToolsState,
    context: Context,
    onOpenToolRoute: (String) -> Unit
) {
    val apps = rememberInstalledAppsLite()
    val scope = rememberCoroutineScope()
    var showPicker by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    val hzChoices = listOf(60, 90, 120, 144)

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.Speed,
                title = "Per-Game Refresh Rate Locker",
                subtitle = "Force 90/120/144Hz per game via Shizuku and revert automatically to ${state.defaultRevertHz}Hz on exit.",
                tierBadge = "Pro (Shizuku)",
                checked = state.refreshLockerEnabled,
                onCheckedChange = { en -> GamingToolsPrefs.update(context) { it.copy(refreshLockerEnabled = en) } },
                accent = AutoGlassPalette.Cyan,
                testTag = "gaming_refresh_locker_toggle"
            )
        }
        item { ShizukuProStatusBanner { onOpenToolRoute("tool/shizuku_pro_tools") } }
        item {
            GlassSectionCard(title = "Instant Refresh Rate Test & Revert") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items = hzChoices, key = { "hz_$it" }) { hz ->
                        Button(
                            onClick = { scope.launch { feedback = GamingToolsActions.applyRefreshRatePro(context, hz) } },
                            colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.CardElevated),
                            border = BorderStroke(1.dp, AutoGlassPalette.Cyan.copy(alpha = 0.45f))
                        ) {
                            Text("${hz}Hz", color = AutoGlassPalette.Cyan, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (feedback.isNotBlank()) Text(feedback, color = AutoGlassPalette.Cyan, fontSize = 12.sp)
                Button(
                    onClick = { showPicker = true },
                    modifier = Modifier.fillMaxWidth().testTag("refresh_add_game_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Assign Refresh Rate to a Game")
                }
            }
        }
        items(state.perGameRefreshHz.entries.toList(), key = { it.key }) { (pkg, hz) ->
            val label = remember(apps, pkg) { apps.firstOrNull { it.packageName == pkg }?.label ?: pkg }
            GlassSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(label, color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text("Locked target: ${hz}Hz", color = AutoGlassPalette.Cyan, fontSize = 12.sp)
                    }
                    IconButton(onClick = {
                        GamingToolsPrefs.update(context) { it.copy(perGameRefreshHz = it.perGameRefreshHz - pkg) }
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Remove game Hz", tint = AutoGlassPalette.Rose)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    hzChoices.forEach { opt ->
                        FilterChip(
                            selected = hz == opt,
                            onClick = { GamingToolsPrefs.update(context) { it.copy(perGameRefreshHz = it.perGameRefreshHz + (pkg to opt)) } },
                            label = { Text("${opt}Hz") }
                        )
                    }
                }
            }
        }
    }

    if (showPicker) {
        GlassAppPickerDialog(
            title = "Select Game for Hz Lock",
            apps = apps,
            onDismiss = { showPicker = false },
            onSelectSingle = { app ->
                GamingToolsPrefs.update(context) { it.copy(perGameRefreshHz = it.perGameRefreshHz + (app.packageName to 120)) }
            }
        )
    }
}

@Composable
private fun LivePingMonitorUi(
    state: GamingToolsState,
    telemetry: GamingLiveTelemetry,
    context: Context
) {
    val canOverlay = Settings.canDrawOverlays(context)
    val lifecycleOwner = LocalLifecycleOwner.current
    // Run live in-screen probe only while lifecycle is STARTED
    LaunchedEffect(state.pingHost, lifecycleOwner) {
        val recent = ArrayDeque<Int>(20)
        var sent = 0
        var lost = 0
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val rtt = GamingToolsActions.measureTcpPingMs(state.pingHost)
                sent++
                if (rtt < 0) lost++
                if (recent.size >= 20) recent.removeFirst()
                recent.addLast(if (rtt < 0) 0 else rtt)
                val copy = recent.toList()
                GamingToolsPrefs.updateTelemetry {
                    it.copy(
                        pingMs = rtt,
                        packetLossPct = (lost * 100) / sent,
                        jitterMs = GamingToolsActions.computeJitter(copy),
                        pingHistory = copy
                    )
                }
                delay(2_000L)
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.NetworkPing,
                title = "Live Ping & Network Monitor",
                subtitle = "Real-time RTT ms, jitter & packet-drop monitor with dockable floating badge.",
                tierBadge = "Free",
                checked = state.pingFloatingBadge,
                onCheckedChange = { en ->
                    GamingToolsPrefs.update(context) { it.copy(pingFloatingBadge = en, pingMonitorEnabled = en) }
                },
                accent = AutoGlassPalette.Emerald,
                testTag = "gaming_ping_badge_toggle"
            )
        }
        if (state.pingFloatingBadge && !canOverlay) {
            item {
                PermissionOnDemandBanner(
                    message = "Grant Display Over Other Apps to show the draggable Ping badge while gaming.",
                    actionLabel = "Grant",
                    onAction = { openPermissionSettings(context, "OVERLAY") }
                )
            }
        }
        item {
            GlassSectionCard(title = "Live Telemetry (${state.pingHost})") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetricPill("PING", if (telemetry.pingMs > 0) "${telemetry.pingMs} ms" else "Loss", AutoGlassPalette.Cyan)
                    MetricPill("JITTER", "${telemetry.jitterMs} ms", AutoGlassPalette.Violet)
                    MetricPill("LOSS", "${telemetry.packetLossPct}%", if (telemetry.packetLossPct > 0) AutoGlassPalette.Rose else AutoGlassPalette.Emerald)
                }
                Spacer(Modifier.height(6.dp))
                PingSparkline(history = telemetry.pingHistory, modifier = Modifier.fillMaxWidth().height(92.dp))
            }
        }
        item {
            GlassSectionCard(title = "Target Game / DNS Server") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("1.1.1.1", "8.8.8.8", "google.com").forEach { host ->
                        FilterChip(
                            selected = state.pingHost == host,
                            onClick = { GamingToolsPrefs.update(context) { it.copy(pingHost = host) } },
                            label = { Text(host) }
                        )
                    }
                }
                OutlinedTextField(
                    value = state.pingHost,
                    onValueChange = { v -> GamingToolsPrefs.update(context) { it.copy(pingHost = v.trim()) } },
                    label = { Text("Custom host / IP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ThermalOverheatGuardUi(
    state: GamingToolsState,
    telemetry: GamingLiveTelemetry,
    context: Context
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val t = GamingToolsActions.readBatteryTempC(context)
                GamingToolsPrefs.updateTelemetry { it.copy(batteryTempC = t) }
                delay(2_000L)
            }
        }
    }
    val temp = telemetry.batteryTempC
    val tempColor = when {
        temp >= state.thermalThresholdC -> AutoGlassPalette.Rose
        temp >= state.thermalThresholdC - 3f -> AutoGlassPalette.Amber
        else -> AutoGlassPalette.Emerald
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.Thermostat,
                title = "Thermal & Overheat Guard",
                subtitle = "Watches live battery temperature during gaming and warns or dims above ${"%.0f".format(state.thermalThresholdC)}°C.",
                tierBadge = "Free",
                checked = state.thermalGuardEnabled,
                onCheckedChange = { en -> GamingToolsPrefs.update(context) { it.copy(thermalGuardEnabled = en) } },
                accent = AutoGlassPalette.Rose,
                testTag = "gaming_thermal_guard_toggle"
            )
        }
        item {
            GlassSectionCard(title = "Live Device Thermal Reading") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text("${"%.1f".format(temp)}°C", color = tempColor, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            if (temp >= state.thermalThresholdC) "Overheat threshold exceeded!" else "Operating in safe thermal zone",
                            color = AutoGlassPalette.TextSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                    MetricPill("LIMIT", "${"%.0f".format(state.thermalThresholdC)}°C", AutoGlassPalette.Amber)
                }
                Text("Overheat Alert Threshold: ${"%.0f".format(state.thermalThresholdC)}°C", color = AutoGlassPalette.TextSecondary, fontSize = 12.5.sp)
                Slider(
                    value = state.thermalThresholdC,
                    onValueChange = { v -> GamingToolsPrefs.update(context) { it.copy(thermalThresholdC = v) } },
                    valueRange = 38f..48f
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-dim display on overheat", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.thermalAutoDim, onCheckedChange = { v -> GamingToolsPrefs.update(context) { it.copy(thermalAutoDim = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("High-priority overheat alert", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.thermalAlertEnabled, onCheckedChange = { v -> GamingToolsPrefs.update(context) { it.copy(thermalAlertEnabled = v) } })
                }
            }
        }
    }
}

@Composable
private fun CrosshairAndAfkLockUi(state: GamingToolsState, context: Context) {
    val canOverlay = Settings.canDrawOverlays(context)
    val paletteColors = listOf("#22D3EE", "#34D399", "#F87171", "#FBBF24", "#A855F7", "#FFFFFF")

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.CenterFocusStrong,
                title = "Floating Crosshair & AFK Touch Lock",
                subtitle = "Customizable centered aiming reticle plus 1-tap OLED black AFK touch-lock overlay.",
                tierBadge = "Free",
                checked = state.crosshairEnabled,
                onCheckedChange = { en -> GamingToolsPrefs.update(context) { it.copy(crosshairEnabled = en) } },
                accent = AutoGlassPalette.Cyan,
                testTag = "gaming_crosshair_toggle"
            )
        }
        if ((state.crosshairEnabled || state.afkTouchLockActive) && !canOverlay) {
            item {
                PermissionOnDemandBanner(
                    message = "Grant Display Over Other Apps to render Crosshair & AFK Touch Lock.",
                    actionLabel = "Grant",
                    onAction = { openPermissionSettings(context, "OVERLAY") }
                )
            }
        }
        item {
            GlassSectionCard(title = "Live Crosshair Preview") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(AutoGlassPalette.Bg),
                    contentAlignment = Alignment.Center
                ) {
                    val cyanFallback = AutoGlassPalette.Cyan
                    val col = remember(state.crosshairColorHex, state.crosshairOpacity, cyanFallback) {
                        val base = runCatching { Color(android.graphics.Color.parseColor(state.crosshairColorHex)) }.getOrDefault(cyanFallback)
                        base.copy(alpha = state.crosshairOpacity)
                    }
                    Canvas(modifier = Modifier.size(72.dp)) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val half = (state.crosshairSizeDp.dp.toPx() / 2f).coerceAtMost(size.minDimension / 2.2f)
                        when (state.crosshairStyle) {
                            CrosshairStyle.DOT -> drawCircle(col, radius = (half * 0.25f).coerceAtLeast(5f), center = Offset(cx, cy))
                            CrosshairStyle.PLUS -> {
                                drawLine(col, Offset(cx - half, cy), Offset(cx + half, cy), strokeWidth = 5f, cap = StrokeCap.Round)
                                drawLine(col, Offset(cx, cy - half), Offset(cx, cy + half), strokeWidth = 5f, cap = StrokeCap.Round)
                            }
                            CrosshairStyle.CIRCLE -> {
                                drawCircle(col, radius = half * 0.72f, center = Offset(cx, cy), style = Stroke(width = 4.5f))
                                drawCircle(col, radius = 4f, center = Offset(cx, cy))
                            }
                            CrosshairStyle.TACTICAL -> {
                                val gap = half * 0.35f
                                drawLine(col, Offset(cx - half, cy), Offset(cx - gap, cy), strokeWidth = 5f, cap = StrokeCap.Round)
                                drawLine(col, Offset(cx + gap, cy), Offset(cx + half, cy), strokeWidth = 5f, cap = StrokeCap.Round)
                                drawLine(col, Offset(cx, cy - half), Offset(cx, cy - gap), strokeWidth = 5f, cap = StrokeCap.Round)
                                drawLine(col, Offset(cx, cy + gap), Offset(cx, cy + half), strokeWidth = 5f, cap = StrokeCap.Round)
                                drawCircle(col, radius = 3.5f, center = Offset(cx, cy))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CrosshairStyle.entries.forEach { st ->
                        FilterChip(
                            selected = state.crosshairStyle == st,
                            onClick = { GamingToolsPrefs.update(context) { it.copy(crosshairStyle = st) } },
                            label = { Text(st.label) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    paletteColors.forEach { hex ->
                        val c = Color(android.graphics.Color.parseColor(hex))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(c)
                                .clickable { GamingToolsPrefs.update(context) { it.copy(crosshairColorHex = hex) } }
                        )
                    }
                }
                Text("Size: ${state.crosshairSizeDp}dp  •  Opacity: ${(state.crosshairOpacity * 100).toInt()}%", color = AutoGlassPalette.TextSecondary, fontSize = 12.sp)
                Slider(
                    value = state.crosshairSizeDp.toFloat(),
                    onValueChange = { v -> GamingToolsPrefs.update(context) { it.copy(crosshairSizeDp = v.toInt()) } },
                    valueRange = 16f..48f
                )
                Slider(
                    value = state.crosshairOpacity,
                    onValueChange = { v -> GamingToolsPrefs.update(context) { it.copy(crosshairOpacity = v) } },
                    valueRange = 0.3f..1f
                )
            }
        }
        item {
            GlassSectionCard(title = "AFK Touch-Lock Screen") {
                Text(
                    "Covers the screen with an OLED black touch shield so auto-battle games keep running safely in your pocket. Double-tap the bottom pill to unlock.",
                    color = AutoGlassPalette.TextSecondary,
                    fontSize = 12.5.sp
                )
                Button(
                    onClick = {
                        if (!canOverlay) openPermissionSettings(context, "OVERLAY")
                        else GamingToolsPrefs.update(context) { it.copy(afkTouchLockActive = true) }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("afk_lock_activate_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Violet)
                ) {
                    Text("Activate OLED AFK Touch Lock")
                }
            }
        }
    }
}

@Composable
private fun InGameEdgeSidebarUi(
    state: GamingToolsState,
    telemetry: GamingLiveTelemetry,
    context: Context
) {
    val canOverlay = Settings.canDrawOverlays(context)
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.Dock,
                title = "In-Game Edge Quick Sidebar",
                subtitle = "Subtle edge handle opening a glassmorphic mini panel for DND, RAM trim, AFK lock, temp & ping.",
                tierBadge = "Free",
                checked = state.edgeSidebarEnabled,
                onCheckedChange = { en -> GamingToolsPrefs.update(context) { it.copy(edgeSidebarEnabled = en) } },
                accent = AutoGlassPalette.Indigo,
                testTag = "gaming_edge_sidebar_toggle"
            )
        }
        if (state.edgeSidebarEnabled && !canOverlay) {
            item {
                PermissionOnDemandBanner(
                    message = "Grant Display Over Other Apps to show the In-Game Edge Quick Sidebar handle.",
                    actionLabel = "Grant",
                    onAction = { openPermissionSettings(context, "OVERLAY") }
                )
            }
        }
        item {
            GlassSectionCard(title = "Edge Handle & Telemetry Display") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.edgeSidebarRight,
                        onClick = { GamingToolsPrefs.update(context) { it.copy(edgeSidebarRight = true) } },
                        label = { Text("Right Edge") }
                    )
                    FilterChip(
                        selected = !state.edgeSidebarRight,
                        onClick = { GamingToolsPrefs.update(context) { it.copy(edgeSidebarRight = false) } },
                        label = { Text("Left Edge") }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Show Live Battery Temp", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.sidebarShowTemp, onCheckedChange = { v -> GamingToolsPrefs.update(context) { it.copy(sidebarShowTemp = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Show Live Ping RTT", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.sidebarShowPing, onCheckedChange = { v -> GamingToolsPrefs.update(context) { it.copy(sidebarShowPing = v) } })
                }
                Button(
                    onClick = { scope.launch { feedback = GamingToolsActions.trimRamQuick(context) } },
                    modifier = Modifier.fillMaxWidth().testTag("sidebar_trim_ram_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                ) {
                    Text("Quick RAM Trim Now")
                }
                if (feedback.isNotBlank() || telemetry.lastActionNote.isNotBlank()) {
                    Text(feedback.ifBlank { telemetry.lastActionNote }, color = AutoGlassPalette.Cyan, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun MetricPill(label: String, value: String, accent: Color) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = AutoGlassPalette.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PingSparkline(history: List<Int>, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AutoGlassPalette.Bg)
            .padding(10.dp)
    ) {
        val sparkColor = AutoGlassPalette.Cyan
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (history.size < 2) return@Canvas
            val maxVal = (history.maxOrNull() ?: 100).coerceAtLeast(60).toFloat()
            val stepX = size.width / (history.size - 1).coerceAtLeast(1)
            val path = Path()
            history.forEachIndexed { idx, v ->
                val x = idx * stepX
                val y = size.height - ((v.coerceAtLeast(0) / maxVal) * size.height * 0.88f) - 4f
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = sparkColor,
                style = Stroke(width = 4f, cap = StrokeCap.Round)
            )
        }
    }
}
