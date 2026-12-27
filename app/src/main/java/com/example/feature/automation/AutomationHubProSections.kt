package com.example.feature.automation

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AppSettingsAlt
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.feature.gaming.GamingToolsPrefs
import com.example.feature.gaming.GamingToolsState

private data class OneTapPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val isActive: (SmartAutomationState, GamingToolsState) -> Boolean,
    val onToggle: (Context, SmartAutomationState, GamingToolsState) -> Unit
)

private data class HubToolItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val isPro: Boolean = false,
    val isEnabled: (SmartAutomationState, GamingToolsState) -> Boolean
)

@Composable
private fun oneTapPresets(): List<OneTapPreset> = listOf(
    OneTapPreset(
        id = "preset_bat_85",
        title = "Battery 85% Guard",
        subtitle = "Alert at 85% + low 20%",
        icon = Icons.Rounded.BatteryChargingFull,
        accent = AutoGlassPalette.Emerald,
        isActive = { a, _ -> a.batteryGuardEnabled && a.chargeLimitPct == 85 },
        onToggle = { ctx, a, _ ->
            SmartAutomationPrefs.update(ctx) { it.copy(batteryGuardEnabled = !a.batteryGuardEnabled, chargeLimitPct = 85, lowBatteryPct = 20) }
        }
    ),
    OneTapPreset(
        id = "preset_sleep",
        title = "Sleep Night Mode",
        subtitle = "10:30 PM DND + 12% dim",
        icon = Icons.Rounded.Bedtime,
        accent = AutoGlassPalette.Violet,
        isActive = { a, _ -> a.sleepEnabled },
        onToggle = { ctx, a, _ ->
            SmartAutomationPrefs.update(ctx) { it.copy(sleepEnabled = !a.sleepEnabled, sleepDnd = true, sleepBrightnessPct = 12) }
        }
    ),
    OneTapPreset(
        id = "preset_earbuds",
        title = "Earbuds Auto-Play",
        subtitle = "65% volume on BT connect",
        icon = Icons.Rounded.BluetoothAudio,
        accent = AutoGlassPalette.Cyan,
        isActive = { a, _ -> a.btAutoPlayEnabled },
        onToggle = { ctx, a, _ ->
            SmartAutomationPrefs.update(ctx) { it.copy(btAutoPlayEnabled = !a.btAutoPlayEnabled, btVolumePct = 65) }
        }
    ),
    OneTapPreset(
        id = "preset_esports",
        title = "Esports Boost",
        subtitle = "Game Mode + Edge Sidebar",
        icon = Icons.Rounded.SportsEsports,
        accent = AutoGlassPalette.Indigo,
        isActive = { _, g -> g.gameModeEnabled && g.edgeSidebarEnabled },
        onToggle = { ctx, _, g ->
            val next = !(g.gameModeEnabled && g.edgeSidebarEnabled)
            GamingToolsPrefs.update(ctx) { it.copy(gameModeEnabled = next, edgeSidebarEnabled = next) }
        }
    ),
    OneTapPreset(
        id = "preset_thermal",
        title = "Overheat 42°C Guard",
        subtitle = "Alert + dim above 42°C",
        icon = Icons.Rounded.Thermostat,
        accent = AutoGlassPalette.Rose,
        isActive = { _, g -> g.thermalGuardEnabled },
        onToggle = { ctx, _, g ->
            GamingToolsPrefs.update(ctx) { it.copy(thermalGuardEnabled = !g.thermalGuardEnabled, thermalThresholdC = 42f) }
        }
    ),
    OneTapPreset(
        id = "preset_focus",
        title = "Focus & Spam Shield",
        subtitle = "Filter spam + focus timer",
        icon = Icons.Rounded.FilterList,
        accent = AutoGlassPalette.Amber,
        isActive = { a, _ -> a.notifFilterEnabled },
        onToggle = { ctx, a, _ ->
            SmartAutomationPrefs.update(ctx) { it.copy(notifFilterEnabled = !a.notifFilterEnabled) }
        }
    )
)

@Composable
private fun smartAutomationItems(): List<HubToolItem> = listOf(
    HubToolItem("auto_battery_guard", "Battery & Charge Guard", "85%/95% charge limit & low battery alert", Icons.Rounded.BatteryChargingFull, AutoGlassPalette.Emerald, false) { a, _ -> a.batteryGuardEnabled },
    HubToolItem("auto_sleep_routine", "Sleep & Night Routine", "Scheduled DND, low brightness & grayscale", Icons.Rounded.Bedtime, AutoGlassPalette.Violet, false) { a, _ -> a.sleepEnabled },
    HubToolItem("auto_bluetooth_play", "Bluetooth & Earbuds Auto-Play", "Auto volume + launch music on connect", Icons.Rounded.BluetoothAudio, AutoGlassPalette.Cyan, false) { a, _ -> a.btAutoPlayEnabled },
    HubToolItem("auto_per_app_profiles", "Per-App Display & Audio", "Auto-rotate, brightness & volume per app", Icons.Rounded.AppSettingsAlt, AutoGlassPalette.Indigo, false) { a, _ -> a.perAppEnabled },
    HubToolItem("auto_notification_filter", "Notification Auto-Filter", "Dismiss spam, mute work chats & highlight OTP", Icons.Rounded.FilterList, AutoGlassPalette.Cyan, false) { a, _ -> a.notifFilterEnabled },
    HubToolItem("auto_gesture_triggers", "Gesture Triggers (Flip & Shake)", "Face-down silence & double-shake torch/app", Icons.Rounded.Sensors, AutoGlassPalette.Violet, false) { a, _ -> a.gestureEnabled },
    HubToolItem("auto_focus_blocker", "Focus & Doom-Scroll Blocker", "Daily app time limits & grayscale nudge", Icons.Rounded.HourglassTop, AutoGlassPalette.Amber, false) { a, _ -> a.focusBlockerEnabled },
    HubToolItem("auto_lock_privacy_flip", "Lock-Screen Privacy Flip", "Disable GPS/BT/NFC on lock, restore on unlock", Icons.Rounded.Lock, AutoGlassPalette.Violet, true) { a, _ -> a.privacyFlipEnabled },
    HubToolItem("auto_smart_network", "Smart Wi-Fi & 4G/5G Switcher", "Trusted SSIDs, Private DNS & data toggle", Icons.Rounded.Wifi, AutoGlassPalette.Cyan, true) { a, _ -> a.smartNetEnabled },
    HubToolItem("auto_hibernate_apps", "Auto-Hibernate Background Apps", "Freeze heavy apps after screen-off", Icons.Rounded.AcUnit, AutoGlassPalette.Indigo, true) { a, _ -> a.hibernateEnabled },
    HubToolItem("auto_scheduled_cleaner", "Scheduled Junk & Cache Alert", "Trim caches & scan APKs on Wi-Fi charging", Icons.Rounded.CleaningServices, AutoGlassPalette.Emerald, false) { a, _ -> a.scheduledCleanerEnabled },
    HubToolItem("auto_qs_tiles", "Quick Settings Automation Tiles", "Pin any DroidHub rule to Quick Settings", Icons.Rounded.DashboardCustomize, AutoGlassPalette.Cyan, false) { _, _ -> true }
)

@Composable
private fun gamingToolItems(): List<HubToolItem> = listOf(
    HubToolItem("gaming_mode_booster", "Auto Game Mode Booster", "DND, brightness lock & RAM trim on game launch", Icons.Rounded.SportsEsports, AutoGlassPalette.Indigo, false) { _, g -> g.gameModeEnabled },
    HubToolItem("gaming_refresh_locker", "Per-Game Refresh Rate Locker", "Force 90/120/144Hz per game & revert on exit", Icons.Rounded.Speed, AutoGlassPalette.Cyan, true) { _, g -> g.refreshLockerEnabled },
    HubToolItem("gaming_ping_monitor", "Live Ping & Network Monitor", "Real-time RTT ms, jitter & floating ping badge", Icons.Rounded.NetworkPing, AutoGlassPalette.Emerald, false) { _, g -> g.pingFloatingBadge || g.pingMonitorEnabled },
    HubToolItem("gaming_thermal_guard", "Thermal & Overheat Guard", "Live temp watcher with 42°C alert & auto-dim", Icons.Rounded.Thermostat, AutoGlassPalette.Rose, false) { _, g -> g.thermalGuardEnabled },
    HubToolItem("gaming_crosshair_afk", "Floating Crosshair & AFK Lock", "Custom reticle overlay + OLED black touch shield", Icons.Rounded.CenterFocusStrong, AutoGlassPalette.Cyan, false) { _, g -> g.crosshairEnabled || g.afkTouchLockActive },
    HubToolItem("gaming_edge_sidebar", "In-Game Edge Quick Sidebar", "Edge panel for DND, RAM trim, temp & ping", Icons.Rounded.Dock, AutoGlassPalette.Violet, false) { _, g -> g.edgeSidebarEnabled }
)

@Composable
fun ReadyMadeOneTapTemplatesStrip(
    onSnackbar: (String) -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        SmartAutomationPrefs.ensureLoaded(context)
        GamingToolsPrefs.ensureLoaded(context)
    }
    val autoState by SmartAutomationPrefs.state.collectAsStateWithLifecycle()
    val gameState by GamingToolsPrefs.state.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = AutoGlassPalette.Cyan, modifier = Modifier.size(18.dp))
            Text("Ready-Made 1-Tap Templates", color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        val presets = oneTapPresets()
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(presets, key = { it.id }) { preset ->
                val active = preset.isActive(autoState, gameState)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (active) preset.accent.copy(alpha = 0.22f) else AutoGlassPalette.Card,
                    border = BorderStroke(1.dp, if (active) preset.accent.copy(alpha = 0.7f) else AutoGlassPalette.Border),
                    modifier = Modifier
                        .width(178.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            preset.onToggle(context, autoState, gameState)
                            onSnackbar(if (active) "${preset.title} paused" else "${preset.title} activated!")
                        }
                        .testTag("one_tap_${preset.id}")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(preset.icon, contentDescription = preset.title, tint = preset.accent, modifier = Modifier.size(20.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (active) AutoGlassPalette.Emerald.copy(alpha = 0.25f) else AutoGlassPalette.CardElevated
                            ) {
                                Text(
                                    text = if (active) "ON" else "1-TAP",
                                    color = if (active) AutoGlassPalette.Emerald else AutoGlassPalette.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(preset.title, color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(preset.subtitle, color = AutoGlassPalette.TextSecondary, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun AutomationAndGamingSuiteSection(
    onOpenToolRoute: (String) -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        SmartAutomationPrefs.ensureLoaded(context)
        GamingToolsPrefs.ensureLoaded(context)
    }
    val autoState by SmartAutomationPrefs.state.collectAsStateWithLifecycle()
    val gameState by GamingToolsPrefs.state.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Smart Automation Suite (12 Tools)", color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        smartAutomationItems().forEach { item ->
            HubToolRowCard(
                item = item,
                enabled = item.isEnabled(autoState, gameState),
                onClick = { onOpenToolRoute("tool/${item.id}") }
            )
        }

        Spacer(Modifier.height(6.dp))
        Text("Gaming Power Tools (6 Tools)", color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        gamingToolItems().forEach { item ->
            HubToolRowCard(
                item = item,
                enabled = item.isEnabled(autoState, gameState),
                onClick = { onOpenToolRoute("tool/${item.id}") }
            )
        }
    }
}

@Composable
private fun HubToolRowCard(
    item: HubToolItem,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AutoGlassPalette.Card,
        border = BorderStroke(1.dp, if (enabled) item.accent.copy(alpha = 0.45f) else AutoGlassPalette.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("hub_tool_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(item.accent.copy(alpha = if (enabled) 0.14f else 0.06f), Color.Transparent)
                    )
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = item.accent.copy(alpha = 0.18f)
            ) {
                Icon(item.icon, contentDescription = item.title, tint = item.accent, modifier = Modifier.padding(9.dp).size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.title, color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (item.isPro) {
                        Surface(shape = RoundedCornerShape(6.dp), color = AutoGlassPalette.Violet.copy(alpha = 0.25f)) {
                            Text("Pro", color = Color(0xFFC4B5FD), fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                        }
                    }
                }
                Text(item.subtitle, color = AutoGlassPalette.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (enabled) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(AutoGlassPalette.Emerald))
                Spacer(Modifier.width(6.dp))
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = AutoGlassPalette.TextSecondary, modifier = Modifier.size(20.dp))
        }
    }
}
