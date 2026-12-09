package com.example.feature.automation

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
internal fun SmartAutomationToolScreenPart2(
    toolId: String,
    state: SmartAutomationState,
    context: Context,
    onOpenToolRoute: (String) -> Unit
) {
    when (toolId) {
        "auto_focus_blocker" -> FocusDoomScrollToolUi(state, context, onOpenToolRoute)
        "auto_lock_privacy_flip" -> LockPrivacyFlipToolUi(state, context, onOpenToolRoute)
        "auto_smart_network" -> SmartNetworkSwitcherToolUi(state, context, onOpenToolRoute)
        "auto_hibernate_apps" -> AutoHibernateToolUi(state, context, onOpenToolRoute)
        "auto_scheduled_cleaner" -> ScheduledCleanerToolUi(state, context, onOpenToolRoute)
        "auto_qs_tiles" -> QuickSettingsTileToolUi(state, context)
    }
}

@Composable
private fun FocusDoomScrollToolUi(
    state: SmartAutomationState,
    context: Context,
    onOpenToolRoute: (String) -> Unit
) {
    val apps = rememberInstalledAppsLite()
    var showPicker by remember { mutableStateOf(false) }
    val hasUsage = hasUsageStatsPermission(context)

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.HourglassTop,
                title = "Focus & Doom-Scroll Blocker",
                subtitle = "Set daily per-app time limits with scheduled focus locks & optional grayscale nudge.",
                tierBadge = "Free + Pro (Shizuku)",
                checked = state.focusBlockerEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(focusBlockerEnabled = en) } },
                accent = AutoGlassPalette.Violet,
                testTag = "auto_focus_blocker_toggle"
            )
        }
        if (state.focusBlockerEnabled && !hasUsage) {
            item {
                PermissionOnDemandBanner(
                    message = "Grant Usage Access to measure daily app time accurately.",
                    actionLabel = "Grant",
                    onAction = { openPermissionSettings(context, "USAGE_STATS") }
                )
            }
        }
        item {
            GlassSectionCard(title = "Focus Options") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Grayscale warning on limit", color = AutoGlassPalette.TextPrimary)
                        Text("Pro (Shizuku) — shifts screen monochrome when over budget", color = AutoGlassPalette.TextSecondary, fontSize = 11.5.sp)
                    }
                    Switch(checked = state.focusGrayscalePro, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(focusGrayscalePro = v) } })
                }
                Button(
                    onClick = { showPicker = true },
                    modifier = Modifier.fillMaxWidth().testTag("focus_add_app_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add App Daily Limit")
                }
            }
        }
        if (state.focusGrayscalePro) {
            item { ShizukuProStatusBanner { onOpenToolRoute("tool/shizuku_pro_tools") } }
        }
        items(state.focusAppLimitsMin.entries.toList(), key = { it.key }) { (pkg, limitMin) ->
            val used = remember(pkg, state.focusBlockerEnabled) {
                if (hasUsage) SmartAutomationExecutor.queryTodayUsageMinutes(context, pkg) else 0
            }
            val label = remember(apps, pkg) { apps.firstOrNull { it.packageName == pkg }?.label ?: pkg }
            GlassSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(label, color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text("Used today: ${used}m / Limit: ${limitMin}m", color = if (used >= limitMin) AutoGlassPalette.Rose else AutoGlassPalette.Cyan, fontSize = 12.sp)
                    }
                    IconButton(onClick = {
                        SmartAutomationPrefs.update(context) { it.copy(focusAppLimitsMin = it.focusAppLimitsMin - pkg) }
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Remove limit", tint = AutoGlassPalette.Rose)
                    }
                }
                Slider(
                    value = limitMin.toFloat(),
                    onValueChange = { v ->
                        SmartAutomationPrefs.update(context) { it.copy(focusAppLimitsMin = it.focusAppLimitsMin + (pkg to v.toInt())) }
                    },
                    valueRange = 10f..180f
                )
            }
        }
    }

    if (showPicker) {
        GlassAppPickerDialog(
            title = "Add Daily Limit App",
            apps = apps,
            onDismiss = { showPicker = false },
            onSelectSingle = { app ->
                SmartAutomationPrefs.update(context) {
                    it.copy(focusAppLimitsMin = it.focusAppLimitsMin + (app.packageName to 30))
                }
            }
        )
    }
}

@Composable
private fun LockPrivacyFlipToolUi(
    state: SmartAutomationState,
    context: Context,
    onOpenToolRoute: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.Lock,
                title = "Lock-Screen Privacy Flip",
                subtitle = "Disables Location, Bluetooth & NFC on screen lock via Shizuku and restores on unlock.",
                tierBadge = "Pro (Shizuku)",
                checked = state.privacyFlipEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(privacyFlipEnabled = en) } },
                accent = AutoGlassPalette.Violet,
                testTag = "auto_lock_privacy_flip_toggle"
            )
        }
        item { ShizukuProStatusBanner { onOpenToolRoute("tool/shizuku_pro_tools") } }
        item {
            GlassSectionCard(title = "Radios & Sensors on Lock") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Disable Location (GPS)", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.privacyDisableLocation, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(privacyDisableLocation = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Disable Bluetooth", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.privacyDisableBluetooth, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(privacyDisableBluetooth = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Disable NFC", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.privacyDisableNfc, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(privacyDisableNfc = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Restore automatically on unlock", color = AutoGlassPalette.Cyan, modifier = Modifier.weight(1f))
                    Switch(checked = state.privacyRestoreOnUnlock, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(privacyRestoreOnUnlock = v) } })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { scope.launch { feedback = SmartAutomationExecutor.applyPrivacyFlip(context, true) } },
                        modifier = Modifier.weight(1f).testTag("privacy_test_lock_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                    ) { Text("Test Lock Flip") }
                    OutlinedButton(
                        onClick = { scope.launch { feedback = SmartAutomationExecutor.applyPrivacyFlip(context, false) } },
                        modifier = Modifier.weight(1f)
                    ) { Text("Restore Radios", color = AutoGlassPalette.Cyan) }
                }
                if (feedback.isNotBlank()) Text(feedback, color = AutoGlassPalette.Cyan, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SmartNetworkSwitcherToolUi(
    state: SmartAutomationState,
    context: Context,
    onOpenToolRoute: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf("") }
    val currentSsid = remember { SmartAutomationExecutor.readCurrentWifiSsid(context) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.Wifi,
                title = "Smart Wi-Fi & 4G/5G Switcher",
                subtitle = "Enforces Private DNS on untrusted Wi-Fi and toggles mobile data cleanly via Shizuku.",
                tierBadge = "Pro (Shizuku)",
                checked = state.smartNetEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(smartNetEnabled = en) } },
                accent = AutoGlassPalette.Cyan,
                testTag = "auto_smart_network_toggle"
            )
        }
        item { ShizukuProStatusBanner { onOpenToolRoute("tool/shizuku_pro_tools") } }
        item {
            GlassSectionCard(title = "Trusted Wi-Fi & DNS Rules") {
                if (currentSsid.isNotBlank()) {
                    Text("Connected Wi-Fi: $currentSsid", color = AutoGlassPalette.Emerald, fontSize = 12.5.sp)
                }
                OutlinedTextField(
                    value = state.trustedSsidsCsv,
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(trustedSsidsCsv = v) } },
                    label = { Text("Trusted Wi-Fi SSIDs (comma-separated)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.untrustedDnsHost,
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(untrustedDnsHost = v) } },
                    label = { Text("Private DNS host on untrusted networks") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Turn off Mobile Data while on Wi-Fi (Pro)", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.autoMobileDataOffOnWifi, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(autoMobileDataOffOnWifi = v) } })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { scope.launch { feedback = SmartAutomationExecutor.evaluateSmartNetwork(context) } },
                        modifier = Modifier.weight(1f).testTag("smart_net_apply_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                    ) { Text("Evaluate Now") }
                    OutlinedButton(
                        onClick = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("DNS Settings", color = AutoGlassPalette.Cyan) }
                }
                if (feedback.isNotBlank()) Text(feedback, color = AutoGlassPalette.Cyan, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun AutoHibernateToolUi(
    state: SmartAutomationState,
    context: Context,
    onOpenToolRoute: (String) -> Unit
) {
    val apps = rememberInstalledAppsLite()
    val scope = rememberCoroutineScope()
    var showPicker by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.AcUnit,
                title = "Auto-Hibernate Background Apps",
                subtitle = "Force-stops or suspends selected heavy apps ${state.hibernateDelayMin}m after screen-off.",
                tierBadge = "Pro (Shizuku)",
                checked = state.hibernateEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(hibernateEnabled = en) } },
                accent = AutoGlassPalette.Indigo,
                testTag = "auto_hibernate_apps_toggle"
            )
        }
        item { ShizukuProStatusBanner { onOpenToolRoute("tool/shizuku_pro_tools") } }
        item {
            GlassSectionCard(title = "Hibernation Rules (${state.hibernatePackages.size} apps)") {
                Text("Delay after screen turns off: ${state.hibernateDelayMin} min", color = AutoGlassPalette.TextSecondary, fontSize = 12.5.sp)
                Slider(
                    value = state.hibernateDelayMin.toFloat(),
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(hibernateDelayMin = v.toInt()) } },
                    valueRange = 1f..15f
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Use Deep Suspend mode (pm suspend)", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.hibernateUseSuspend, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(hibernateUseSuspend = v) } })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.weight(1f)) {
                        Text("Pick Apps (${state.hibernatePackages.size})", color = AutoGlassPalette.Cyan)
                    }
                    Button(
                        onClick = { scope.launch { feedback = SmartAutomationExecutor.hibernateSelectedApps(context) } },
                        modifier = Modifier.weight(1f).testTag("hibernate_run_now_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                    ) { Text("Hibernate Now") }
                }
                if (feedback.isNotBlank()) Text(feedback, color = AutoGlassPalette.Emerald, fontSize = 12.sp)
            }
        }
    }

    if (showPicker) {
        GlassAppPickerDialog(
            title = "Select Heavy Background Apps",
            apps = apps,
            selectedPackages = state.hibernatePackages,
            multiSelect = true,
            onDismiss = { showPicker = false },
            onToggleMulti = { app, add ->
                SmartAutomationPrefs.update(context) { s ->
                    s.copy(hibernatePackages = if (add) s.hibernatePackages + app.packageName else s.hibernatePackages - app.packageName)
                }
            }
        )
    }
}

@Composable
private fun ScheduledCleanerToolUi(
    state: SmartAutomationState,
    context: Context,
    onOpenToolRoute: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.CleaningServices,
                title = "Scheduled Junk & Cache Alert",
                subtitle = "Runs automatically while charging on Wi-Fi to trim caches & flag leftover APKs.",
                tierBadge = "Free + Pro (Shizuku)",
                checked = state.scheduledCleanerEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(scheduledCleanerEnabled = en) } },
                accent = AutoGlassPalette.Emerald,
                testTag = "auto_scheduled_cleaner_toggle"
            )
        }
        if (state.cleanerTrimCachePro) {
            item { ShizukuProStatusBanner { onOpenToolRoute("tool/shizuku_pro_tools") } }
        }
        item {
            GlassSectionCard(title = "Automatic Maintenance Tasks") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Trim system app caches", color = AutoGlassPalette.TextPrimary)
                        Text("Pro (Shizuku) — executes pm trim-caches safely", color = AutoGlassPalette.TextSecondary, fontSize = 11.5.sp)
                    }
                    Switch(checked = state.cleanerTrimCachePro, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(cleanerTrimCachePro = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Scan Downloads for large leftover APKs", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.cleanerScanLargeApks, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(cleanerScanLargeApks = v) } })
                }
                Text("Last result: ${state.cleanerLastSummary}", color = AutoGlassPalette.Cyan, fontSize = 12.5.sp)
                Button(
                    enabled = !running,
                    onClick = {
                        running = true
                        scope.launch {
                            SmartAutomationExecutor.runScheduledCleanerNow(context)
                            running = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("scheduled_cleaner_run_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (running) "Scanning..." else "Run Cleanup & Scan Now")
                }
            }
        }
    }
}

@Composable
private fun QuickSettingsTileToolUi(state: SmartAutomationState, context: Context) {
    var feedback by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.DashboardCustomize,
                title = "Quick Settings Automation Tiles",
                subtitle = "Pin any A2Z DroidHub automation action straight into Android's Quick Settings shade.",
                tierBadge = "Free",
                checked = true,
                onCheckedChange = {},
                accent = AutoGlassPalette.Cyan,
                testTag = "auto_qs_tiles_toggle"
            )
        }
        item {
            GlassSectionCard(title = "Select Tile Action") {
                AutomationQuickTileActions.options.forEach { opt ->
                    val selected = state.qsTileActionId == opt.id
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (opt.isPro) "${opt.label} • Pro (Shizuku)" else opt.label,
                                color = if (selected) AutoGlassPalette.Cyan else AutoGlassPalette.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(opt.subtitle, color = AutoGlassPalette.TextSecondary, fontSize = 11.5.sp)
                        }
                        FilterChip(
                            selected = selected,
                            onClick = {
                                SmartAutomationPrefs.update(context) {
                                    it.copy(qsTileActionId = opt.id, qsTileLabel = opt.label)
                                }
                            },
                            label = { Text(if (selected) "Active" else "Select") }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Button(
                    onClick = {
                        AutomationQuickTileActions.requestPinTile(context) { msg -> feedback = msg }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("qs_tile_pin_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                ) {
                    Text("Pin \"${state.qsTileLabel}\" Tile to Quick Settings")
                }
                if (feedback.isNotBlank()) Text(feedback, color = AutoGlassPalette.Emerald, fontSize = 12.sp)
            }
        }
    }
}
