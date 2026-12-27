package com.example.feature.automation

import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AppSettingsAlt
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import com.example.feature.tools.system.DroidHubNotificationListenerService
import com.example.core.ui.droidHubTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object AutoGlassPalette {
    val Bg: Color @Composable get() = droidHubTokens().background
    val BgAlt: Color @Composable get() = droidHubTokens().background
    val Card: Color @Composable get() = droidHubTokens().card
    val CardElevated: Color @Composable get() = droidHubTokens().cardSub
    val Border: Color @Composable get() = Color.Transparent
    val Indigo: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF7C9BFF) else Color(0xFF2447D5)
    val Violet: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFB093FF) else Color(0xFF6D28D9)
    val Cyan: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val Emerald: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF34D399) else Color(0xFF15803D)
    val Amber: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
    val Rose: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFF87171) else Color(0xFFDC2626)
    val TextPrimary: Color @Composable get() = droidHubTokens().textPrimary
    val TextSecondary: Color @Composable get() = droidHubTokens().textSecondary
}

data class InstalledAppLite(val packageName: String, val label: String)

@Composable
fun rememberInstalledAppsLite(): List<InstalledAppLite> {
    val context = LocalContext.current
    val apps by produceState(initialValue = emptyList<InstalledAppLite>(), context) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            runCatching {
                pm.getInstalledApplications(0)
                    .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                    .map { InstalledAppLite(it.packageName, pm.getApplicationLabel(it).toString()) }
                    .sortedBy { it.label.lowercase() }
            }.getOrDefault(emptyList())
        }
    }
    return apps
}

fun hasUsageStatsPermission(context: Context): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

fun openPermissionSettings(context: Context, key: String) {
    val pkgUri = Uri.parse("package:${context.packageName}")
    val intent = when (key) {
        "DND" -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        "WRITE_SETTINGS" -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkgUri)
        "USAGE_STATS" -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        "NOTIF_LISTENER" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        "OVERLAY" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri)
        else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

@Composable
fun GlassToolHeaderCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tierBadge: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accent: Color = AutoGlassPalette.Indigo,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = AutoGlassPalette.Card,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.18f), AutoGlassPalette.Card, AutoGlassPalette.Cyan.copy(alpha = 0.08f))
                    )
                )
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accent.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = AutoGlassPalette.Cyan,
                        modifier = Modifier.padding(12.dp).size(24.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title, color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(2.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (tierBadge.contains("Pro")) AutoGlassPalette.Violet.copy(alpha = 0.24f) else AutoGlassPalette.Emerald.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = tierBadge,
                            color = if (tierBadge.contains("Pro")) Color(0xFFC4B5FD) else AutoGlassPalette.Emerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, color = AutoGlassPalette.TextSecondary, fontSize = 12.5.sp, lineHeight = 17.sp)
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.testTag(testTag),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accent
                    )
                )
            }
        }
    }
}

@Composable
fun GlassSectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AutoGlassPalette.Card,
        border = BorderStroke(1.dp, AutoGlassPalette.Border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!title.isNullOrBlank()) {
                Text(title, color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
            }
            content()
        }
    }
}

@Composable
fun PermissionOnDemandBanner(
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    isWarning: Boolean = true
) {
    val tint = if (isWarning) AutoGlassPalette.Amber else AutoGlassPalette.Cyan
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(message, color = AutoGlassPalette.TextPrimary, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onAction) {
                Text(actionLabel, color = tint, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
fun ShizukuProStatusBanner(onOpenShizukuHub: () -> Unit) {
    val context = LocalContext.current
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { ShizukuManager.refreshStatus(context) }
    val ready = status == ShizukuStatus.READY
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (ready) AutoGlassPalette.Emerald.copy(alpha = 0.12f) else AutoGlassPalette.Violet.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, (if (ready) AutoGlassPalette.Emerald else AutoGlassPalette.Violet).copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Security,
                contentDescription = "Shizuku Status",
                tint = if (ready) AutoGlassPalette.Emerald else Color(0xFFC4B5FD),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (ready) "Pro (Shizuku) Active" else "Pro (Shizuku) Inactive",
                    color = AutoGlassPalette.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Text(
                    if (ready) "System-level toggles will run automatically."
                    else "Graceful fallback active. Enable Shizuku for silent system toggles.",
                    color = AutoGlassPalette.TextSecondary,
                    fontSize = 11.5.sp
                )
            }
            if (!ready) {
                TextButton(onClick = onOpenShizukuHub) {
                    Text("Setup", color = AutoGlassPalette.Cyan, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun GlassAppPickerDialog(
    title: String,
    apps: List<InstalledAppLite>,
    selectedPackages: Set<String> = emptySet(),
    multiSelect: Boolean = false,
    onDismiss: () -> Unit,
    onSelectSingle: (InstalledAppLite) -> Unit = {},
    onToggleMulti: (InstalledAppLite, Boolean) -> Unit = { _, _ -> }
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps else apps.filter {
            it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AutoGlassPalette.Card,
        title = { Text(title, color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search installed apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        val checked = app.packageName in selectedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (multiSelect) onToggleMulti(app, !checked)
                                    else {
                                        onSelectSingle(app)
                                        onDismiss()
                                    }
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (multiSelect) {
                                Checkbox(checked = checked, onCheckedChange = { onToggleMulti(app, it) })
                                Spacer(Modifier.width(6.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(app.label, color = AutoGlassPalette.TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, color = AutoGlassPalette.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = AutoGlassPalette.Cyan) }
        }
    )
}

@Composable
fun SmartAutomationToolScreen(
    toolId: String,
    onOpenToolRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { SmartAutomationPrefs.ensureLoaded(context) }
    val state by SmartAutomationPrefs.state.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AutoGlassPalette.Bg)
    ) {
        when (toolId) {
            "auto_battery_guard" -> BatteryChargeGuardToolUi(state, context)
            "auto_sleep_routine" -> SleepNightRoutineToolUi(state, context, onOpenToolRoute)
            "auto_bluetooth_play" -> BluetoothAutoPlayToolUi(state, context)
            "auto_per_app_profiles" -> PerAppProfilesToolUi(state, context)
            "auto_notification_filter" -> NotificationAutoFilterToolUi(state, context)
            "auto_gesture_triggers" -> GestureTriggersToolUi(state, context)
            else -> SmartAutomationToolScreenPart2(toolId, state, context, onOpenToolRoute)
        }
    }
}

@Composable
private fun BatteryChargeGuardToolUi(state: SmartAutomationState, context: Context) {
    val presets = listOf(80, 85, 90, 95)
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.BatteryChargingFull,
                title = "Battery & Charge Guard",
                subtitle = "Alerts at custom charge limit (${state.chargeLimitPct}%) and low-battery threshold (${state.lowBatteryPct}%).",
                tierBadge = "Free",
                checked = state.batteryGuardEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(batteryGuardEnabled = en) } },
                accent = AutoGlassPalette.Emerald,
                testTag = "auto_battery_guard_toggle"
            )
        }
        item {
            GlassSectionCard(title = "Charge Limit Alert (${state.chargeLimitPct}%)") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items = presets, key = { "preset_$it" }) { pct ->
                        FilterChip(
                            selected = state.chargeLimitPct == pct,
                            onClick = { SmartAutomationPrefs.update(context) { it.copy(chargeLimitPct = pct) } },
                            label = { Text("$pct%") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AutoGlassPalette.Indigo.copy(alpha = 0.35f),
                                selectedLabelColor = AutoGlassPalette.TextPrimary
                            )
                        )
                    }
                }
                Slider(
                    value = state.chargeLimitPct.toFloat(),
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(chargeLimitPct = v.toInt()) } },
                    valueRange = 60f..100f,
                    colors = SliderDefaults.colors(thumbColor = AutoGlassPalette.Cyan, activeTrackColor = AutoGlassPalette.Indigo)
                )
            }
        }
        item {
            GlassSectionCard(title = "Low-Battery Power Reminder (${state.lowBatteryPct}%)") {
                Slider(
                    value = state.lowBatteryPct.toFloat(),
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(lowBatteryPct = v.toInt()) } },
                    valueRange = 5f..40f,
                    colors = SliderDefaults.colors(thumbColor = AutoGlassPalette.Amber, activeTrackColor = AutoGlassPalette.Amber)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Play chime alert when triggered", color = AutoGlassPalette.TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = state.chargeAlertSound,
                        onCheckedChange = { on -> SmartAutomationPrefs.update(context) { it.copy(chargeAlertSound = on) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun SleepNightRoutineToolUi(
    state: SmartAutomationState,
    context: Context,
    onOpenToolRoute: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf("") }
    val nm = remember { context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager }
    val hasDnd = nm?.isNotificationPolicyAccessGranted == true
    val hasWrite = Settings.System.canWrite(context)

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.Bedtime,
                title = "Sleep & Night Routine",
                subtitle = "Scheduled DND, low brightness, ringtone mute & optional Pro grayscale.",
                tierBadge = "Free + Pro (Shizuku)",
                checked = state.sleepEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(sleepEnabled = en) } },
                accent = AutoGlassPalette.Violet,
                testTag = "auto_sleep_routine_toggle"
            )
        }
        if (state.sleepEnabled && (!hasDnd || !hasWrite)) {
            item {
                PermissionOnDemandBanner(
                    message = if (!hasDnd) "Grant Do Not Disturb access to silence nights automatically."
                    else "Grant Modify System Settings to lower screen brightness automatically.",
                    actionLabel = "Grant",
                    onAction = { openPermissionSettings(context, if (!hasDnd) "DND" else "WRITE_SETTINGS") }
                )
            }
        }
        item {
            GlassSectionCard(title = "Schedule (${"%02d:%02d".format(state.sleepStartHour, state.sleepStartMin)} → ${"%02d:%02d".format(state.sleepEndHour, state.sleepEndMin)})") {
                Text("Start hour: ${state.sleepStartHour}:00", color = AutoGlassPalette.TextSecondary, fontSize = 12.5.sp)
                Slider(
                    value = state.sleepStartHour.toFloat(),
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(sleepStartHour = v.toInt()) } },
                    valueRange = 19f..23f
                )
                Text("Wake-up restore hour: ${state.sleepEndHour}:00", color = AutoGlassPalette.TextSecondary, fontSize = 12.5.sp)
                Slider(
                    value = state.sleepEndHour.toFloat(),
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(sleepEndHour = v.toInt()) } },
                    valueRange = 4f..11f
                )
                Text("Night brightness: ${state.sleepBrightnessPct}%", color = AutoGlassPalette.TextSecondary, fontSize = 12.5.sp)
                Slider(
                    value = state.sleepBrightnessPct.toFloat(),
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(sleepBrightnessPct = v.toInt()) } },
                    valueRange = 5f..40f
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Enable Do Not Disturb", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.sleepDnd, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(sleepDnd = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mute Ringtone", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.sleepMuteRingtone, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(sleepMuteRingtone = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Grayscale Screen", color = AutoGlassPalette.TextPrimary)
                        Text("Pro (Shizuku) — eye-friendly monochrome night mode", color = AutoGlassPalette.TextSecondary, fontSize = 11.5.sp)
                    }
                    Switch(checked = state.sleepGrayscalePro, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(sleepGrayscalePro = v) } })
                }
            }
        }
        if (state.sleepGrayscalePro) {
            item { ShizukuProStatusBanner { onOpenToolRoute("tool/shizuku_pro_tools") } }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { scope.launch { feedback = SmartAutomationExecutor.applySleepRoutine(context, true) } },
                    modifier = Modifier.weight(1f).testTag("sleep_apply_now_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start Night Now")
                }
                OutlinedButton(
                    onClick = { scope.launch { feedback = SmartAutomationExecutor.applySleepRoutine(context, false) } },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Restore Morning", color = AutoGlassPalette.Cyan)
                }
            }
            if (feedback.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(feedback, color = AutoGlassPalette.Cyan, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun BluetoothAutoPlayToolUi(state: SmartAutomationState, context: Context) {
    val apps = rememberInstalledAppsLite()
    var showPicker by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.BluetoothAudio,
                title = "Bluetooth & Earbuds Auto-Play",
                subtitle = "On headset/earbuds connect, set media volume and launch your music app.",
                tierBadge = "Free",
                checked = state.btAutoPlayEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(btAutoPlayEnabled = en) } },
                accent = AutoGlassPalette.Cyan,
                testTag = "auto_bluetooth_play_toggle"
            )
        }
        item {
            GlassSectionCard(title = "Music App & Target Volume") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Target Media App", color = AutoGlassPalette.TextSecondary, fontSize = 12.sp)
                        Text(state.btMusicAppName.ifBlank { "Tap to choose app" }, color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.testTag("bt_choose_app_btn")) {
                        Text("Choose", color = AutoGlassPalette.Cyan)
                    }
                }
                Text("Target Media Volume: ${state.btVolumePct}%", color = AutoGlassPalette.TextSecondary, fontSize = 12.5.sp)
                Slider(
                    value = state.btVolumePct.toFloat(),
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(btVolumePct = v.toInt()) } },
                    valueRange = 10f..100f
                )
                Button(
                    onClick = { feedback = SmartAutomationExecutor.triggerBluetoothAutoPlay(context) },
                    modifier = Modifier.fillMaxWidth().testTag("bt_test_autoplay_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
                ) {
                    Text("Test Volume & Launch Now")
                }
                if (feedback.isNotBlank()) Text(feedback, color = AutoGlassPalette.Emerald, fontSize = 12.sp)
            }
        }
    }

    if (showPicker) {
        GlassAppPickerDialog(
            title = "Select Music / Audio App",
            apps = apps,
            onDismiss = { showPicker = false },
            onSelectSingle = { app ->
                SmartAutomationPrefs.update(context) {
                    it.copy(btMusicPackage = app.packageName, btMusicAppName = app.label)
                }
            }
        )
    }
}

@Composable
private fun PerAppProfilesToolUi(state: SmartAutomationState, context: Context) {
    val apps = rememberInstalledAppsLite()
    var showPicker by remember { mutableStateOf(false) }
    val hasUsage = hasUsageStatsPermission(context)
    val hasWrite = Settings.System.canWrite(context)

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.AppSettingsAlt,
                title = "Per-App Display & Audio Profiles",
                subtitle = "Auto-apply custom rotation, brightness & media volume whenever chosen apps open.",
                tierBadge = "Free",
                checked = state.perAppEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(perAppEnabled = en) } },
                accent = AutoGlassPalette.Indigo,
                testTag = "auto_per_app_profiles_toggle"
            )
        }
        if (state.perAppEnabled && (!hasUsage || !hasWrite)) {
            item {
                PermissionOnDemandBanner(
                    message = if (!hasUsage) "Grant Usage Access to detect active foreground apps."
                    else "Grant Modify System Settings to adjust rotation & brightness.",
                    actionLabel = "Grant",
                    onAction = { openPermissionSettings(context, if (!hasUsage) "USAGE_STATS" else "WRITE_SETTINGS") }
                )
            }
        }
        item {
            Button(
                onClick = { showPicker = true },
                modifier = Modifier.fillMaxWidth().testTag("per_app_add_btn"),
                colors = ButtonDefaults.buttonColors(containerColor = AutoGlassPalette.Indigo)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add App Profile")
            }
        }
        items(state.perAppProfiles, key = { it.packageName }) { profile ->
            GlassSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(profile.appName, color = AutoGlassPalette.TextPrimary, fontWeight = FontWeight.Bold)
                        Text(profile.packageName, color = AutoGlassPalette.TextSecondary, fontSize = 11.sp)
                    }
                    IconButton(onClick = {
                        SmartAutomationPrefs.update(context) {
                            it.copy(perAppProfiles = it.perAppProfiles.filterNot { p -> p.packageName == profile.packageName })
                        }
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Remove profile", tint = AutoGlassPalette.Rose)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-Rotate", color = AutoGlassPalette.TextSecondary, modifier = Modifier.weight(1f))
                    Switch(
                        checked = profile.autoRotate,
                        onCheckedChange = { rot ->
                            SmartAutomationPrefs.update(context) { s ->
                                s.copy(perAppProfiles = s.perAppProfiles.map { if (it.packageName == profile.packageName) it.copy(autoRotate = rot) else it })
                            }
                        }
                    )
                }
                Text("Brightness: ${profile.brightnessPct}%  •  Media Volume: ${profile.mediaVolumePct}%", color = AutoGlassPalette.Cyan, fontSize = 12.sp)
                Slider(
                    value = profile.brightnessPct.toFloat(),
                    onValueChange = { bri ->
                        SmartAutomationPrefs.update(context) { s ->
                            s.copy(perAppProfiles = s.perAppProfiles.map { if (it.packageName == profile.packageName) it.copy(brightnessPct = bri.toInt()) else it })
                        }
                    },
                    valueRange = 10f..100f
                )
                Slider(
                    value = profile.mediaVolumePct.toFloat(),
                    onValueChange = { vol ->
                        SmartAutomationPrefs.update(context) { s ->
                            s.copy(perAppProfiles = s.perAppProfiles.map { if (it.packageName == profile.packageName) it.copy(mediaVolumePct = vol.toInt()) else it })
                        }
                    },
                    valueRange = 0f..100f
                )
            }
        }
    }

    if (showPicker) {
        GlassAppPickerDialog(
            title = "Add Per-App Profile",
            apps = apps,
            onDismiss = { showPicker = false },
            onSelectSingle = { app ->
                SmartAutomationPrefs.update(context) { s ->
                    if (s.perAppProfiles.any { it.packageName == app.packageName }) s
                    else s.copy(perAppProfiles = s.perAppProfiles + PerAppProfile(app.packageName, app.label))
                }
            }
        )
    }
}

@Composable
private fun NotificationAutoFilterToolUi(state: SmartAutomationState, context: Context) {
    val listenerConnected by DroidHubNotificationListenerService.isConnected.collectAsStateWithLifecycle()
    val apps = rememberInstalledAppsLite()
    var showWorkAppPicker by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.FilterList,
                title = "Notification Auto-Filter",
                subtitle = "Auto-dismiss spam keywords, mute work-hour chats & highlight OTP/payment alerts.",
                tierBadge = "Free",
                checked = state.notifFilterEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(notifFilterEnabled = en) } },
                accent = AutoGlassPalette.Cyan,
                testTag = "auto_notification_filter_toggle"
            )
        }
        if (state.notifFilterEnabled && !listenerConnected) {
            item {
                PermissionOnDemandBanner(
                    message = "Enable Notification Access for A2Z DroidHub to filter spam and highlight OTPs.",
                    actionLabel = "Enable",
                    onAction = { openPermissionSettings(context, "NOTIF_LISTENER") }
                )
            }
        }
        item {
            GlassSectionCard(title = "Spam Auto-Dismiss Keywords") {
                OutlinedTextField(
                    value = state.spamKeywordsCsv,
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(spamKeywordsCsv = v) } },
                    label = { Text("Comma-separated spam words") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item {
            GlassSectionCard(title = "OTP & Payment Priority Highlight") {
                OutlinedTextField(
                    value = state.highlightKeywordsCsv,
                    onValueChange = { v -> SmartAutomationPrefs.update(context) { it.copy(highlightKeywordsCsv = v) } },
                    label = { Text("Priority highlight words") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = AutoGlassPalette.Emerald, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Matching OTP/bank alerts bypass filters and post a crisp priority alert.", color = AutoGlassPalette.TextSecondary, fontSize = 12.sp)
                }
            }
        }
        item {
            GlassSectionCard(title = "Work-Hour Chat Mute (${state.workStartHour}:00–${state.workEndHour}:00)") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mute selected chat apps during work hours", color = AutoGlassPalette.TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.workMuteEnabled, onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(workMuteEnabled = v) } })
                }
                OutlinedButton(onClick = { showWorkAppPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Select Chat Apps (${state.workMutedPackages.size} chosen)", color = AutoGlassPalette.Cyan)
                }
            }
        }
    }

    if (showWorkAppPicker) {
        GlassAppPickerDialog(
            title = "Select Work-Muted Apps",
            apps = apps,
            selectedPackages = state.workMutedPackages,
            multiSelect = true,
            onDismiss = { showWorkAppPicker = false },
            onToggleMulti = { app, add ->
                SmartAutomationPrefs.update(context) { s ->
                    val next = if (add) s.workMutedPackages + app.packageName else s.workMutedPackages - app.packageName
                    s.copy(workMutedPackages = next)
                }
            }
        )
    }
}

@Composable
private fun GestureTriggersToolUi(state: SmartAutomationState, context: Context) {
    val apps = rememberInstalledAppsLite()
    var showAppPicker by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassToolHeaderCard(
                icon = Icons.Rounded.Sensors,
                title = "Gesture Triggers (Flip & Shake)",
                subtitle = "Face-down silence/DND and double-shake flashlight or instant app launch.",
                tierBadge = "Free",
                checked = state.gestureEnabled,
                onCheckedChange = { en -> SmartAutomationPrefs.update(context) { it.copy(gestureEnabled = en) } },
                accent = AutoGlassPalette.Violet,
                testTag = "auto_gesture_triggers_toggle"
            )
        }
        item {
            GlassSectionCard(title = "Flip Phone Face-Down") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Silence / DND when placed face-down", color = AutoGlassPalette.TextPrimary)
                        Text("Uses proximity & accelerometer sensors", color = AutoGlassPalette.TextSecondary, fontSize = 11.5.sp)
                    }
                    Switch(
                        checked = state.flipToSilenceEnabled,
                        onCheckedChange = { v -> SmartAutomationPrefs.update(context) { it.copy(flipToSilenceEnabled = v) } }
                    )
                }
            }
        }
        item {
            GlassSectionCard(title = "Double-Shake Action") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("FLASHLIGHT" to "Flashlight", "LAUNCH_APP" to "Launch App", "NONE" to "Off").forEach { (id, label) ->
                        FilterChip(
                            selected = state.shakeAction == id,
                            onClick = { SmartAutomationPrefs.update(context) { it.copy(shakeAction = id) } },
                            label = { Text(label) }
                        )
                    }
                }
                if (state.shakeAction == "LAUNCH_APP") {
                    OutlinedButton(onClick = { showAppPicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Target App: ${state.shakeTargetAppName.ifBlank { "Choose" }}", color = AutoGlassPalette.Cyan)
                    }
                }
                Text("Shake Sensitivity", color = AutoGlassPalette.TextSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("LOW", "MEDIUM", "HIGH").forEach { sens ->
                        FilterChip(
                            selected = state.shakeSensitivity == sens,
                            onClick = { SmartAutomationPrefs.update(context) { it.copy(shakeSensitivity = sens) } },
                            label = { Text(sens) }
                        )
                    }
                }
                OutlinedButton(
                    onClick = { SmartAutomationExecutor.toggleFlashlight(context) },
                    modifier = Modifier.fillMaxWidth().testTag("gesture_test_torch_btn")
                ) {
                    Icon(Icons.Rounded.FlashlightOn, contentDescription = null, tint = AutoGlassPalette.Cyan)
                    Spacer(Modifier.width(6.dp))
                    Text("Test Flashlight Toggle", color = AutoGlassPalette.Cyan)
                }
            }
        }
    }

    if (showAppPicker) {
        GlassAppPickerDialog(
            title = "Choose Shake Launch App",
            apps = apps,
            onDismiss = { showAppPicker = false },
            onSelectSingle = { app ->
                SmartAutomationPrefs.update(context) {
                    it.copy(shakeTargetPackage = app.packageName, shakeTargetAppName = app.label)
                }
            }
        )
    }
}
