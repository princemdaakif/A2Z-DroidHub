package com.example.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.core.display.DisplayRefreshInfo
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsColors
import com.example.core.ui.DsIcon
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsThemeSwatchCard
import com.example.core.ui.DsType
import com.example.data.local.UserSettings
import com.example.feature.store.AppUpdateNotificationManager
import com.example.ui.theme.AppAccent
import com.example.ui.theme.AppThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val WHATSAPP_COMMUNITY_URL = "https://chat.whatsapp.com/IqGsESbDNDNHUWuK4d6t85?s=cl&p=a&iam=2"
private const val INSTAGRAM_APP_URL = "https://instagram.com/_u/princemdaakif"
private const val INSTAGRAM_WEB_URL = "https://instagram.com/princemdaakif"

@Composable
internal fun SettingsCategorySubScreen(
    category: SettingsCategory,
    settings: UserSettings,
    refreshInfo: DisplayRefreshInfo,
    cacheSize: String,
    isCheckingUpdates: Boolean,
    viewModel: SettingsViewModel,
    onOpenWidgetPicker: () -> Unit,
    onOpenToolRoute: (String) -> Unit,
    onOpenLastCrashReport: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    onExportJson: () -> Unit,
    onImportJson: () -> Unit
) {
    val context = LocalContext.current
    val autoBackupState by viewModel.autoBackupUiState.collectAsStateWithLifecycle()

    LazyColumn(
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.lg)
    ) {
        when (category) {
            SettingsCategory.APPEARANCE -> {
                item(key = "app_theme") {
                    DsSectionHeader("Theme mode")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                        listOf(
                            AppThemeMode.LIGHT to "Light",
                            AppThemeMode.DARK to "Dark",
                            AppThemeMode.SYSTEM to "System default"
                        ).forEachIndexed { idx, (mode, label) ->
                            SettingsRadioRow(
                                title = label,
                                selected = settings.themeMode == mode || (mode == AppThemeMode.DARK && settings.themeMode == AppThemeMode.AMOLED),
                                onClick = { viewModel.setThemeMode(mode) }
                            )
                            if (idx < 2) SettingsDivider()
                        }
                    }
                }
                item(key = "app_color") {
                    val isDarkPreview = when (settings.themeMode) {
                        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                        AppThemeMode.LIGHT -> false
                        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
                    }
                    DsSectionHeader("Dynamic & accent color")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        SettingsSwitchRow(
                            title = "Dynamic color (Material You)",
                            subtitle = "Use wallpaper colors on Android 12+ (off uses DroidHub colors)",
                            checked = settings.dynamicColorEnabled,
                            onCheckedChange = viewModel::setDynamicColorEnabled
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Spacer(Modifier.height(DsSpace.md))
                        Text(
                            text = "Accent color · ${settings.accent.label}",
                            style = DsType.label.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.sm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppAccent.entries.forEach { accent ->
                                val swatchColor = if (isDarkPreview) accent.darkPrimary else accent.lightPrimary
                                val isSelected = !settings.dynamicColorEnabled && settings.accent == accent
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                        .clickable { viewModel.setAccent(accent) }
                                        .testTag("settings_accent_dot_${accent.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "${accent.label} selected",
                                            tint = if (isDarkPreview) Color(0xFF0B1418) else Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(DsSpace.lg))
                    DsSectionHeader(
                        title = "Theme gallery",
                        subtitle = "Live previews of 8 curated palettes"
                    )
                    Spacer(Modifier.height(DsSpace.sm))
                    Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                        AppAccent.entries.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                            ) {
                                pair.forEach { accent ->
                                    DsThemeSwatchCard(
                                        accent = accent,
                                        selected = !settings.dynamicColorEnabled && settings.accent == accent,
                                        isDarkPreview = isDarkPreview,
                                        onClick = { viewModel.setAccent(accent) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_theme_${accent.name.lowercase()}")
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                item(key = "app_text_icons") {
                    DsSectionHeader("Text size & icons")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                        listOf("SMALL" to "Small", "NORMAL" to "Normal (Default)", "LARGE" to "Large").forEachIndexed { idx, (code, label) ->
                            SettingsRadioRow(
                                title = label,
                                selected = settings.textScaleLevel == code,
                                onClick = { viewModel.setTextScaleLevel(code) }
                            )
                            if (idx < 2) SettingsDivider()
                        }
                    }
                    Spacer(Modifier.height(DsSpace.md))
                    DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                        listOf("ROUNDED" to "Material Symbols Rounded", "OUTLINED" to "Material Symbols Outlined").forEachIndexed { idx, (code, label) ->
                            SettingsRadioRow(
                                title = label,
                                selected = settings.iconStyle == code,
                                onClick = { viewModel.setIconStyle(code) }
                            )
                            if (idx == 0) SettingsDivider()
                        }
                    }
                }
            }

            SettingsCategory.DISPLAY_PERFORMANCE -> {
                item(key = "disp_hz") {
                    DsSectionHeader(
                        title = "Refresh rate",
                        subtitle = "Current: ${refreshInfo.currentHz} Hz · Max at this resolution: ${refreshInfo.maxHz} Hz"
                    )
                    Spacer(Modifier.height(DsSpace.sm))
                    val supportedRates = remember(refreshInfo) {
                        val valid = listOf(60, 90, 120, 144, 165).filter { r ->
                            refreshInfo.supportedRatesHz.any { kotlin.math.abs(it - r) <= 3 }
                        }
                        listOf(0) + valid.ifEmpty { listOf(refreshInfo.maxHz.coerceAtLeast(60)) }
                    }
                    DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                        supportedRates.forEachIndexed { idx, hz ->
                            val label = if (hz == 0) "Auto (Up to ${refreshInfo.maxHz} Hz)" else "$hz Hz"
                            SettingsRadioRow(
                                title = label,
                                selected = settings.preferredRefreshRateHz == hz,
                                onClick = { viewModel.setPreferredRefreshRateHz(hz) }
                            )
                            if (idx < supportedRates.lastIndex) SettingsDivider()
                        }
                    }
                }
                item(key = "disp_perf") {
                    DsSectionHeader("Home layout & performance")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        SettingsSwitchRow(
                            title = "Simple mode",
                            subtitle = "Show compact Favorites and category shortcuts on Home",
                            checked = settings.simpleModeEnabled,
                            onCheckedChange = viewModel::setSimpleModeEnabled,
                            modifier = Modifier.testTag("settings_simple_mode_row")
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        SettingsSwitchRow(
                            title = "Reduce animations",
                            subtitle = "Minimize screen transitions and press motion",
                            checked = settings.reduceAnimations,
                            onCheckedChange = viewModel::setReduceAnimations
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        SettingsSwitchRow(
                            title = "Data saver for lists",
                            subtitle = "Load compact text rows before remote app icons",
                            checked = settings.dataSaverLists,
                            onCheckedChange = viewModel::setDataSaverLists
                        )
                    }
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard(
                        modifier = Modifier
                            .clip(DsRadius.shapeLg)
                            .clickable { onOpenToolRoute("performance_monitor") }
                            .testTag("settings_performance_monitor_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Performance Monitor",
                                    style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Cold startup timing, slow frame %, and HTTP median/p95 latencies",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Open Performance Monitor",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            SettingsCategory.UPDATES_NOTIFICATIONS -> {
                item(key = "upd_notifs") {
                    UpdatesAndNotificationsSection(
                        settings = settings,
                        isCheckingUpdates = isCheckingUpdates,
                        viewModel = viewModel
                    )
                }
            }

            SettingsCategory.APPS_DOWNLOADS -> {
                item(key = "apps_dl_loc") {
                    DsSectionHeader("Download location")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                        listOf(
                            "APP_EXTERNAL" to "App external files (Recommended)",
                            "DOWNLOADS" to "Public Downloads folder"
                        ).forEachIndexed { idx, (code, label) ->
                            SettingsRadioRow(
                                title = label,
                                selected = settings.downloadLocation == code,
                                onClick = { viewModel.setDownloadLocation(code) }
                            )
                            if (idx == 0) SettingsDivider()
                        }
                    }
                }
                item(key = "apps_installer") {
                    DsSectionHeader("Installer behavior")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        SettingsSwitchRow(
                            title = "Ask before install",
                            subtitle = "Show confirmation dialog with source and version before downloading",
                            checked = settings.askBeforeInstall,
                            onCheckedChange = viewModel::setAskBeforeInstall
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        SettingsSwitchRow(
                            title = "Delete APK after install",
                            subtitle = "Automatically free storage once installation succeeds",
                            checked = settings.deleteApkAfterInstall,
                            onCheckedChange = viewModel::setDeleteApkAfterInstall
                        )
                    }
                }
                item(key = "apps_github_token") {
                    var tokenInput by remember { mutableStateOf("") }
                    DsSectionHeader("GitHub token (optional)")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        Text(
                            text = if (settings.hasGitHubToken) {
                                "Personal token stored encrypted in DataStore (raises GitHub API search limit)."
                            } else {
                                "Optional personal access token stored encrypted via Android Keystore to avoid GitHub rate limits."
                            },
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = { tokenInput = it },
                            modifier = Modifier.fillMaxWidth().testTag("settings_github_token_input"),
                            placeholder = { Text(if (settings.hasGitHubToken) "Enter new token to replace" else "ghp_...") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            shape = DsRadius.shapeSm
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            Button(
                                onClick = {
                                    viewModel.saveGitHubToken(tokenInput)
                                    tokenInput = ""
                                },
                                enabled = tokenInput.isNotBlank()
                            ) { Text("Save token") }
                            if (settings.hasGitHubToken) {
                                OutlinedButton(onClick = { viewModel.saveGitHubToken("") }) {
                                    Text("Clear token")
                                }
                            }
                        }
                    }
                }
                item(key = "apps_cache") {
                    DsSurfaceCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("APK & app cache", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                                Text("Currently using $cacheSize", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FilledTonalButton(onClick = viewModel::clearAllCaches) { Text("Clear") }
                        }
                    }
                }
            }

            SettingsCategory.BATTERY_DEVICE -> {
                item(key = "bat_alerts") {
                    DsSectionHeader("Battery alerts")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        SettingsSwitchRow(
                            title = "Charge level reminder",
                            subtitle = "Alert when battery reaches ${settings.batteryAlertLevelPct}%",
                            checked = settings.batteryAlertLevelEnabled,
                            onCheckedChange = { viewModel.setBatteryAlerts(levelEnabled = it) }
                        )
                        if (settings.batteryAlertLevelEnabled) {
                            Slider(
                                value = settings.batteryAlertLevelPct.toFloat(),
                                onValueChange = { viewModel.setBatteryAlerts(levelPct = it.roundToInt()) },
                                valueRange = 60f..95f,
                                steps = 6
                            )
                        }
                        Spacer(Modifier.height(DsSpace.sm))
                        SettingsSwitchRow(
                            title = "Full charge alert (100%)",
                            subtitle = "Notify when charging reaches 100%",
                            checked = settings.batteryAlertFullEnabled,
                            onCheckedChange = { viewModel.setBatteryAlerts(fullEnabled = it) }
                        )
                        Spacer(Modifier.height(DsSpace.sm))
                        SettingsSwitchRow(
                            title = "High temperature alert",
                            subtitle = "Alert above ${"%.0f".format(settings.batteryHighTempThresholdC)} °C",
                            checked = settings.batteryHighTempAlertEnabled,
                            onCheckedChange = { viewModel.setBatteryAlerts(highTempEnabled = it) }
                        )
                        if (settings.batteryHighTempAlertEnabled) {
                            Slider(
                                value = settings.batteryHighTempThresholdC,
                                onValueChange = { viewModel.setBatteryAlerts(highTempThresholdC = it.roundToInt().toFloat()) },
                                valueRange = 36f..50f,
                                steps = 13
                            )
                        }
                    }
                }
                item(key = "bat_monitoring") {
                    DsSectionHeader("Monitoring & widgets")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        SettingsSwitchRow(
                            title = "Live floating overlay",
                            subtitle = "Floating CPU, RAM, battery & FPS meter",
                            checked = settings.overlayEnabled,
                            onCheckedChange = viewModel::setOverlayEnabled
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        SettingsSwitchRow(
                            title = "Foreground status notification",
                            subtitle = "Show ongoing battery temperature and RAM monitor",
                            checked = settings.liveMonitorEnabled,
                            onCheckedChange = viewModel::setLiveMonitor
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        Text("Widget refresh interval", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                        Spacer(Modifier.height(DsSpace.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            listOf(15, 30, 60).forEach { min ->
                                val selected = settings.widgetRefreshMinutes == min
                                FilledTonalButton(
                                    onClick = { viewModel.setWidgetRefreshMinutes(min) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (selected) "✓ ${min}m" else "${min}m", style = DsType.label)
                                }
                            }
                        }
                        Spacer(Modifier.height(DsSpace.md))
                        OutlinedButton(
                            onClick = onOpenWidgetPicker,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(DsSpace.sm))
                            Text("Browse home screen widgets")
                        }
                    }
                }
                item(key = "bat_pro_tools") {
                    DsSectionHeader("Pro Tools (Shizuku)")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard(
                        modifier = Modifier
                            .clip(DsRadius.shapeLg)
                            .clickable { onOpenToolRoute("tool/shizuku_pro_tools") }
                            .testTag("settings_pro_tools_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Shizuku Pro Tools",
                                    style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Battery saver, force-stop/freeze, auto charge limit & dev shortcuts",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Open Pro Tools",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard(
                        modifier = Modifier
                            .clip(DsRadius.shapeLg)
                            .clickable { onOpenToolRoute("tool/permission_center") }
                            .testTag("settings_permission_center_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Permission Center",
                                    style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Shizuku status, special permissions, Play Protect install guide & Pro registry",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Open Permission Center",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard(
                        modifier = Modifier
                            .clip(DsRadius.shapeLg)
                            .clickable { onOpenToolRoute("tool/pro_tutorials") }
                            .testTag("settings_tutorials_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Pro & Install Tutorials",
                                    style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Step-by-step guides for Component Blocker, Installer, Doze, Wakeups, Jobs & Play Protect",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Open Tutorials",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            SettingsCategory.NETWORK_PRIVACY -> {
                item(key = "net_blocker") {
                    DsSectionHeader("Local privacy tools")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        SettingsSwitchRow(
                            title = "Local DNS ad & tracker blocker",
                            subtitle = "Filter ad domains locally without external servers",
                            checked = settings.adBlockVpnEnabled,
                            onCheckedChange = viewModel::setAdBlockVpnPreference
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            FilledTonalButton(
                                onClick = { onOpenToolRoute("tool/local_vpn_blocker") },
                                modifier = Modifier.weight(1f)
                            ) { Text("Blocker rules") }
                            FilledTonalButton(
                                onClick = { onOpenToolRoute("tool/app_lock") },
                                modifier = Modifier.weight(1f)
                            ) { Text("App lock") }
                        }
                        Spacer(Modifier.height(DsSpace.sm))
                        OutlinedButton(
                            onClick = { onOpenToolRoute("tool/permission_center") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open Permission Center")
                        }
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        SettingsSwitchRow(
                            title = "Save recent history",
                            subtitle = "Off by default for privacy. When enabled, saves recently opened tools, frequent chips, and searches locally. Downloads, transfers, install log, and backups are always preserved.",
                            checked = settings.saveRecentHistory,
                            onCheckedChange = viewModel::setSaveRecentHistory,
                            modifier = Modifier.testTag("settings_save_recent_history_switch")
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        SettingsSwitchRow(
                            title = "Offline mode (Pause remote fetches)",
                            subtitle = "Pauses background Price Tracker & catalog downloads. Storage Cleaner and Scanner & PDF Tools always work 100% offline.",
                            checked = settings.offlineModeEnabled,
                            onCheckedChange = viewModel::setOfflineModeEnabled,
                            modifier = Modifier.testTag("settings_offline_mode_row")
                        )
                        Spacer(Modifier.height(DsSpace.sm))
                        Text(
                            text = "Privacy — Storage Cleaner: Scans files, duplicates (SHA-256), and app sizes strictly on your device via MediaStore & StorageStatsManager. Never uploads filenames or media.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.xs))
                        Text(
                            text = "Privacy — Scanner & PDF Tools: Scans, crops, signatures, OCR text, and PDF edits run 100% offline using bundled ML Kit and PdfBox. Files stay in your chosen Documents folder.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.xs))
                        Text(
                            text = "Privacy — Price Tracker: Only fetches the shopping URLs you explicitly add. Optional affiliate keys stay local, and enabling Offline Mode pauses all price checks.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.xs))
                        Text(
                            text = "Privacy — Self-Updater: Queries only GitHub Releases (princemdaakif/A2Z-DroidHub), verifies SHA-256 checksums and signing keys locally before installing, and respects Offline Mode.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.xs))
                        Text(
                            text = "Privacy — Edge Panel: Works 100% offline with zero Accessibility service, zero analytics, and on-device Room storage for pinned apps, favorite contacts, notes, and clipboard history.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                item(key = "net_dns_favs") {
                    DsSectionHeader("Favorite Private DNS providers")
                    Spacer(Modifier.height(DsSpace.sm))
                    val presets = listOf(
                        "AdGuard DNS" to "dns.adguard-dns.com",
                        "Cloudflare 1.1.1.1" to "one.one.one.one",
                        "Quad9 Security" to "dns.quad9.net",
                        "Mullvad AdBlock" to "adblock.dns.mullvad.net",
                        "ControlD Malware + Ads" to "p2.freedns.controld.com"
                    )
                    DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                        presets.forEachIndexed { idx, (name, host) ->
                            val fav = host in settings.favoriteDnsHostnames
                            SettingsSwitchRow(
                                title = name,
                                subtitle = host,
                                checked = fav,
                                onCheckedChange = { viewModel.toggleFavoriteDns(host) },
                                modifier = Modifier.padding(horizontal = DsSpace.lg, vertical = DsSpace.sm)
                            )
                            if (idx < presets.lastIndex) SettingsDivider()
                        }
                    }
                }
                item(key = "net_clear_history") {
                    DsSurfaceCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Clear local history", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                                Text(
                                    "Removes unpinned clipboard items, QR scan history and frequent tool logs",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(DsSpace.md))
                            OutlinedButton(onClick = viewModel::clearHistory) { Text("Clear") }
                        }
                    }
                }
            }

            SettingsCategory.STORAGE_DATA -> {
                item(key = "stor_backup") {
                    DsSectionHeader("Backup & restore")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        Text(
                            text = "Export your preferences to a portable JSON file or restore them on another device.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            Button(onClick = onExportJson, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(DsSpace.xs))
                                Text("Backup JSON")
                            }
                            FilledTonalButton(onClick = onImportJson, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(DsSpace.xs))
                                Text("Restore")
                            }
                        }
                    }
                }
                item(key = "stor_auto_backup") {
                    com.example.feature.settings.backup.AutoBackupSettingsSection(
                        uiState = autoBackupState,
                        onSelectFrequency = viewModel::setAutoBackupFrequency,
                        onSelectRetention = viewModel::setAutoBackupRetention,
                        onToggleChargingOnly = viewModel::setAutoBackupChargingOnly,
                        onRunBackupNow = viewModel::runAutoBackupNow,
                        onRestoreSnapshot = viewModel::restoreAutoBackup,
                        onDeleteSnapshot = viewModel::deleteAutoBackup
                    )
                }
                item(key = "stor_cleaner_pdf_price_prefs") {
                    DsSectionHeader("Cleaner, PDF & Price Tracker defaults")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        SettingsSwitchRow(
                            title = "Weekly Storage Cleaner scan alert",
                            subtitle = "Notify once a week when at least 25 MB of reclaimable items are found",
                            checked = settings.cleanerWeeklyNotifEnabled,
                            onCheckedChange = { viewModel.setCleanerSettings(weeklyNotifEnabled = it) }
                        )
                        Spacer(Modifier.height(DsSpace.sm))
                        Text("Old screenshots & WhatsApp media threshold", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                        Spacer(Modifier.height(DsSpace.xs))
                        Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            listOf(30, 90, 180).forEach { days ->
                                val selected = settings.cleanerAgeThresholdDays == days
                                FilledTonalButton(
                                    onClick = { viewModel.setCleanerSettings(ageDays = days) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (selected) "✓ ${days}d" else "${days}d", style = DsType.label)
                                }
                            }
                        }
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        Text("Scanner & PDF default quality (${settings.pdfDefaultFolder})", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                        Spacer(Modifier.height(DsSpace.xs))
                        Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            listOf("LOW" to "Low", "MEDIUM" to "Medium", "HIGH" to "High").forEach { (key, label) ->
                                val selected = settings.pdfDefaultQuality == key
                                FilledTonalButton(
                                    onClick = { viewModel.setPdfSettings(defaultQuality = key) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (selected) "✓ $label" else label, style = DsType.label)
                                }
                            }
                        }
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        Text("Price Tracker background check interval", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                        Spacer(Modifier.height(DsSpace.xs))
                        Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                            listOf(15 to "15m", 30 to "30m", 60 to "1h", 360 to "6h").forEach { (mins, label) ->
                                val selected = settings.priceCheckIntervalMinutes == mins
                                FilledTonalButton(
                                    onClick = { viewModel.setPriceTrackerInterval(mins) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (selected) "✓ $label" else label, style = DsType.label)
                                }
                            }
                        }
                    }
                }
                item(key = "stor_cache_reset") {
                    var showResetDialog by remember { mutableStateOf(false) }
                    DsSectionHeader("Cache & reset")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Clear cache", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                                Text("Cached APKs and temporary files: $cacheSize", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FilledTonalButton(onClick = viewModel::clearAllCaches) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(DsSpace.xs))
                                Text("Clear")
                            }
                        }
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Reset app", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                                Text("Restore all settings to factory defaults", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(onClick = { showResetDialog = true }) {
                                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(DsSpace.xs))
                                Text("Reset")
                            }
                        }
                    }

                    if (showResetDialog) {
                        AlertDialog(
                            onDismissRequest = { showResetDialog = false },
                            title = { Text("Reset A2Z DroidHub?") },
                            text = { Text("This resets all preferences, clears cached APKs and unpinned history, and restores default update intervals.") },
                            confirmButton = {
                                Button(onClick = {
                                    showResetDialog = false
                                    viewModel.resetApp()
                                }) { Text("Reset") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showResetDialog = false }) { Text("Cancel") }
                            }
                        )
                    }
                }
            }

            SettingsCategory.LANGUAGE -> {
                item(key = "lang_list") {
                    val langs = listOf(
                        "en" to "English",
                        "hi" to "हिन्दी (Hindi)",
                        "es" to "Español (Spanish)",
                        "de" to "Deutsch (German)"
                    )
                    DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                        langs.forEachIndexed { idx, (code, label) ->
                            SettingsRadioRow(
                                title = label,
                                selected = settings.languageCode == code,
                                onClick = { viewModel.setLanguage(code) }
                            )
                            if (idx < langs.lastIndex) SettingsDivider()
                        }
                    }
                }
            }

            SettingsCategory.ABOUT_COMMUNITY -> {
                item(key = "about_info") {
                    var showLicenses by remember { mutableStateOf(false) }
                    val (_, installerSourceLabel) = remember {
                        com.example.feature.selfupdate.SelfUpdateVerifier.getInstallerInfo(context)
                    }
                    val lastUpdatedText = remember {
                        val ts = com.example.feature.selfupdate.SelfUpdateVerifier.getLastUpdateTimeMs(context)
                        if (ts > 0L) {
                            java.text.DateFormat.getDateTimeInstance(
                                java.text.DateFormat.MEDIUM,
                                java.text.DateFormat.SHORT
                            ).format(Date(ts))
                        } else {
                            "Unknown"
                        }
                    }
                    DsSurfaceCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("A2Z DroidHub", style = DsType.sectionTitle)
                                Text(
                                    text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${if (com.example.core.flavor.FlavorFeatures.isFullVersion) "Full" else "Lite"}",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Installer: $installerSourceLabel",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Last updated: $lastUpdatedText",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(DsIcon.size)
                            )
                        }
                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.sm))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DsRadius.shapeSm)
                                .clickable { onOpenToolRoute("verify_app") }
                                .padding(vertical = DsSpace.sm)
                                .testTag("settings_verify_app_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Verify this app", style = DsType.body)
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(DsIcon.size))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DsRadius.shapeSm)
                                .clickable { onOpenToolRoute("security_help") }
                                .padding(vertical = DsSpace.sm)
                                .testTag("settings_security_help_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Security warning help", style = DsType.body)
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(DsIcon.size))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DsRadius.shapeSm)
                                .clickable { onOpenToolRoute("self_update_test") }
                                .padding(vertical = DsSpace.sm)
                                .testTag("settings_update_test_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Update test", style = DsType.body)
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(DsIcon.size))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DsRadius.shapeSm)
                                .clickable { showLicenses = true }
                                .padding(vertical = DsSpace.sm),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Open-source licenses", style = DsType.body)
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(DsIcon.size))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DsRadius.shapeSm)
                                .clickable { onOpenWhatsNew() }
                                .padding(vertical = DsSpace.sm)
                                .testTag("settings_whats_new_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("What's new in 2.1", style = DsType.body)
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(DsIcon.size))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DsRadius.shapeSm)
                                .clickable { onOpenLastCrashReport() }
                                .padding(vertical = DsSpace.sm)
                                .testTag("settings_last_crash_report_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Last crash report", style = DsType.body)
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(DsIcon.size))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DsRadius.shapeSm)
                                .clickable { onOpenToolRoute("app_logs") }
                                .padding(vertical = DsSpace.sm)
                                .testTag("settings_local_logs_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Local logs", style = DsType.body)
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(DsIcon.size))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DsRadius.shapeSm)
                                .clickable { onOpenToolRoute("performance_monitor") }
                                .padding(vertical = DsSpace.sm)
                                .testTag("settings_about_perf_monitor_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Performance monitor", style = DsType.body)
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(DsIcon.size))
                        }
                    }

                    if (showLicenses) {
                        AlertDialog(
                            onDismissRequest = { showLicenses = false },
                            title = { Text("Open-source licenses & credits") },
                            text = {
                                Text(
                                    "Built with Jetpack Compose, Material 3, Room, Hilt, WorkManager, Glance, Retrofit, OkHttp, Moshi, Coil, ZXing, ML Kit, LiteRT, MediaPipe Tasks, ONNX Runtime Mobile, Apache Commons Compress & XZ, Apache POI (Apache 2.0 / MIT).\n\n" +
                                        "AI Photo Studio Open-Source Models: Anime4K (bloc97, MIT), U-2-Net / ISNet (Apache 2.0), MODNet (ZHKKKe, Apache 2.0), NAFNet (Megvii, MIT), SCUNet (cszn, MIT), MI-GAN (Picsart, MIT weights), LaMa (advimman, Apache 2.0), MobileSAM (ChaoningZhang, Apache 2.0), GFPGAN v1.4 (TencentARC, Apache 2.0), DDColor (piddnad, Apache 2.0), Depth Anything V2 (Apache 2.0), Magenta Style Transfer & MediaPipe Selfie Segmentation (Apache 2.0), PaddleOCR PP-OCRv4 (Apache 2.0).\n\n" +
                                        "Debloater package descriptions & recommendations include data from Universal Android Debloater Next Generation (UAD-ng), licensed under GPL-3.0."
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { showLicenses = false }) { Text("Close") }
                            }
                        )
                    }
                }

                item(key = "about_self_update") {
                    val selfUpdateState by viewModel.selfUpdateState.collectAsStateWithLifecycle()
                    var showSelfUpdateLog by remember { mutableStateOf(false) }
                    val migrationExportLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.CreateDocument("application/json")
                    ) { uri -> uri?.let(viewModel::exportMigrationBackupToUri) }
                    val migrationImportLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.OpenDocument()
                    ) { uri -> uri?.let(viewModel::importMigrationBackupFromUri) }

                    DsSectionHeader("App updates")
                    Spacer(Modifier.height(DsSpace.sm))
                    DsSurfaceCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Check for A2Z DroidHub updates",
                                    style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong)
                                )
                                val lastCheckedLabel = if (selfUpdateState.lastCheckedMs > 0L) {
                                    val fmt = java.text.DateFormat.getDateTimeInstance(
                                        java.text.DateFormat.SHORT,
                                        java.text.DateFormat.SHORT
                                    )
                                    "Last checked: ${fmt.format(Date(selfUpdateState.lastCheckedMs))}"
                                } else {
                                    "Never checked yet"
                                }
                                Text(
                                    text = if (selfUpdateState.statusMessage.isNotBlank()) {
                                        "${selfUpdateState.statusMessage}\n$lastCheckedLabel"
                                    } else {
                                        lastCheckedLabel
                                    },
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(DsSpace.sm))
                            Button(
                                enabled = selfUpdateState.stage != com.example.feature.selfupdate.SelfUpdateStage.CHECKING,
                                onClick = { viewModel.checkSelfUpdateNow() },
                                modifier = Modifier.testTag("settings_check_self_update_btn")
                            ) {
                                if (selfUpdateState.stage == com.example.feature.selfupdate.SelfUpdateStage.CHECKING) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Check now")
                                }
                            }
                        }

                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.sm))

                        Text(
                            text = "Automatic update mode",
                            style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong)
                        )
                        Spacer(Modifier.height(DsSpace.xs))
                        com.example.feature.selfupdate.SelfUpdateMode.entries.forEachIndexed { idx, mode ->
                            SettingsRadioRow(
                                title = mode.title,
                                subtitle = mode.subtitle,
                                selected = selfUpdateState.mode == mode,
                                onClick = { viewModel.setSelfUpdateMode(mode) },
                                modifier = Modifier.testTag("settings_self_update_mode_${mode.name.lowercase()}")
                            )
                            if (idx < com.example.feature.selfupdate.SelfUpdateMode.entries.lastIndex) {
                                SettingsDivider()
                            }
                        }

                        Spacer(Modifier.height(DsSpace.sm))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))

                        SettingsSwitchRow(
                            title = "Auto-check for updates",
                            subtitle = "Automatically check GitHub releases on app resume and schedule",
                            checked = selfUpdateState.autoCheckEnabled,
                            onCheckedChange = viewModel::setSelfUpdateAutoCheckEnabled,
                            modifier = Modifier.testTag("settings_self_update_auto_check_switch")
                        )
                        if (selfUpdateState.autoCheckEnabled) {
                            Spacer(Modifier.height(DsSpace.xs))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(DsSpace.sm),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Check every",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                listOf(3, 6, 12).forEach { hrs ->
                                    FilterChip(
                                        selected = selfUpdateState.checkIntervalHours == hrs,
                                        onClick = { viewModel.setSelfUpdateCheckIntervalHours(hrs) },
                                        label = { Text("${hrs}h") },
                                        modifier = Modifier.testTag("settings_self_update_interval_${hrs}h")
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(DsSpace.sm))
                        SettingsSwitchRow(
                            title = "Wi-Fi only",
                            subtitle = "Only check and download updates on Wi-Fi",
                            checked = selfUpdateState.wifiOnly,
                            onCheckedChange = viewModel::setSelfUpdateWifiOnly,
                            modifier = Modifier.testTag("settings_self_update_wifi_only_switch")
                        )
                        Spacer(Modifier.height(DsSpace.sm))
                        SettingsSwitchRow(
                            title = "Only while charging",
                            subtitle = "Wait until the phone is plugged in before background updates",
                            checked = selfUpdateState.chargingOnly,
                            onCheckedChange = viewModel::setSelfUpdateChargingOnly,
                            modifier = Modifier.testTag("settings_self_update_charging_only_switch")
                        )
                        Spacer(Modifier.height(DsSpace.sm))
                        SettingsSwitchRow(
                            title = "Include beta builds",
                            subtitle = "Also check GitHub pre-release tags for early builds (off by default)",
                            checked = selfUpdateState.includeBeta,
                            onCheckedChange = viewModel::setSelfUpdateIncludeBeta,
                            modifier = Modifier.testTag("settings_include_beta_switch")
                        )

                        Spacer(Modifier.height(DsSpace.md))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(DsSpace.md))

                        OutlinedButton(
                            onClick = { viewModel.previewSelfUpdateMessage() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_self_update_preview_btn")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Preview update message")
                        }
                        Spacer(Modifier.height(DsSpace.sm))

                        Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            OutlinedButton(
                                onClick = {
                                    migrationExportLauncher.launch(viewModel.suggestedMigrationFileName())
                                },
                                modifier = Modifier.weight(1f).testTag("settings_migration_export_btn")
                            ) {
                                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Export backup")
                            }
                            FilledTonalButton(
                                onClick = { migrationImportLauncher.launch(arrayOf("application/json", "*/*")) },
                                modifier = Modifier.weight(1f).testTag("settings_migration_restore_btn")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Restore backup")
                            }
                        }
                        Spacer(Modifier.height(DsSpace.xs))
                        Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            TextButton(
                                onClick = { onOpenToolRoute("self_update_test") },
                                modifier = Modifier.weight(1f).testTag("settings_open_update_test_btn")
                            ) {
                                Text("Update test")
                            }
                            TextButton(
                                onClick = { showSelfUpdateLog = true },
                                modifier = Modifier.weight(1f).testTag("settings_self_update_log_btn")
                            ) {
                                Text("Install log (${selfUpdateState.installLog.size})")
                            }
                        }
                    }

                    if (showSelfUpdateLog) {
                        com.example.feature.selfupdate.SelfUpdateInstallLogDialog(
                            entries = selfUpdateState.installLog,
                            releaseHistory = selfUpdateState.releaseHistory,
                            onClear = viewModel::clearSelfUpdateInstallLog,
                            onDismiss = { showSelfUpdateLog = false }
                        )
                    }
                }

                item(key = "about_whatsapp") {
                    DsSurfaceCard(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.testTag("settings_whatsapp_community_card")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(DsIcon.boxSize)
                                    .clip(DsRadius.shapeSm)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Forum,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(DsIcon.size)
                                )
                            }
                            Spacer(Modifier.width(DsSpace.md))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "WhatsApp Community",
                                    style = DsType.sectionTitle,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Join for app updates, tips & feedback",
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        Spacer(Modifier.height(DsSpace.md))
                        Button(
                            onClick = { openWhatsAppCommunity(context) },
                            modifier = Modifier.fillMaxWidth().testTag("settings_whatsapp_join_btn")
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(DsSpace.sm))
                            Text("Join WhatsApp Community")
                        }
                    }
                }

                // Centered developer card at the very end
                item(key = "about_developer_card") {
                    DsSurfaceCard(
                        modifier = Modifier.testTag("settings_developer_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = DsSpace.sm),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
                        ) {
                            Text(
                                text = "Developed by Mohammed Aakif",
                                style = DsType.sectionTitle,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                                    .clickable { openDeveloperInstagram(context) }
                                    .padding(horizontal = DsSpace.lg, vertical = DsSpace.sm)
                                    .testTag("settings_developer_instagram_btn"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = "Instagram",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "@princemdaakif",
                                    style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdatesAndNotificationsSection(
    settings: UserSettings,
    isCheckingUpdates: Boolean,
    viewModel: SettingsViewModel
) {
    val context = LocalContext.current
    val diagnostics by viewModel.notificationDiagnostics.collectAsStateWithLifecycle()
    var showNotifRationale by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.setUpdateNotifications(true)
        viewModel.refreshNotificationDiagnostics()
    }
    val systemSettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.refreshNotificationDiagnostics()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshNotificationDiagnostics()
    }

    Column(verticalArrangement = Arrangement.spacedBy(DsSpace.lg)) {
        DsSurfaceCard {
            SettingsSwitchRow(
                title = "Notify about app updates",
                subtitle = "Post grouped update alerts when a new app update appears",
                checked = settings.updateNotificationsEnabled,
                onCheckedChange = { wantEnable ->
                    if (wantEnable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        showNotifRationale = true
                    } else {
                        viewModel.setUpdateNotifications(wantEnable)
                    }
                }
            )
            Spacer(Modifier.height(DsSpace.md))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(DsSpace.md))
            SettingsSwitchRow(
                title = "Wi-Fi only",
                subtitle = "Run scheduled update checks only on unmetered Wi-Fi",
                checked = settings.updateWifiOnly,
                onCheckedChange = { viewModel.setUpdateConstraints(it, settings.updateChargingOnly) }
            )
            Spacer(Modifier.height(DsSpace.md))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(DsSpace.md))
            SettingsSwitchRow(
                title = "Only while charging",
                subtitle = "Save battery by checking updates while plugged in",
                checked = settings.updateChargingOnly,
                onCheckedChange = { viewModel.setUpdateConstraints(settings.updateWifiOnly, it) }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
            DsSectionHeader("Check interval")
            DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                listOf(0 to "Manual only", 3 to "Every 3 hours", 6 to "Every 6 hours (Default)", 12 to "Every 12 hours", 24 to "Once a day")
                    .forEachIndexed { idx, (hrs, label) ->
                        SettingsRadioRow(
                            title = label,
                            selected = settings.updateIntervalHours == hrs,
                            onClick = { viewModel.setUpdateIntervalHours(hrs) }
                        )
                        if (idx < 4) SettingsDivider()
                    }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
            DsSectionHeader("Quiet hours")
            DsSurfaceCard {
                SettingsSwitchRow(
                    title = "Enable quiet hours",
                    subtitle = if (settings.quietHoursEnabled) {
                        "Mute update alerts from ${formatHour(settings.quietHoursStartHour)} to ${formatHour(settings.quietHoursEndHour)}"
                    } else {
                        "Pause update notifications overnight"
                    },
                    checked = settings.quietHoursEnabled,
                    onCheckedChange = { viewModel.setQuietHours(enabled = it) }
                )
                if (settings.quietHoursEnabled) {
                    Spacer(Modifier.height(DsSpace.md))
                    Text("Start: ${formatHour(settings.quietHoursStartHour)}", style = DsType.label)
                    Slider(
                        value = settings.quietHoursStartHour.toFloat(),
                        onValueChange = { viewModel.setQuietHours(startHour = it.roundToInt()) },
                        valueRange = 0f..23f,
                        steps = 22
                    )
                    Text("End: ${formatHour(settings.quietHoursEndHour)}", style = DsType.label)
                    Slider(
                        value = settings.quietHoursEndHour.toFloat(),
                        onValueChange = { viewModel.setQuietHours(endHour = it.roundToInt()) },
                        valueRange = 0f..23f,
                        steps = 22
                    )
                }
            }
        }

        DsSurfaceCard {
            val lastCheckedLabel = remember(settings.lastUpdateCheckMs) {
                if (settings.lastUpdateCheckMs <= 0L) "Never checked"
                else SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(settings.lastUpdateCheckMs))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Manual check", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                    Text(
                        text = "Last checked: $lastCheckedLabel",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = viewModel::checkUpdatesNow,
                    enabled = !isCheckingUpdates,
                    modifier = Modifier.testTag("settings_check_updates_now_btn")
                ) {
                    if (isCheckingUpdates) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(DsSpace.xs))
                    Text(if (isCheckingUpdates) "Checking..." else "Check now")
                }
            }
        }

        // "Why no notification?" live diagnostic card
        Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
            DsSectionHeader(
                title = "Why no notification?",
                subtitle = "Live check of permissions, channels, battery & background scheduler"
            )
            DsSurfaceCard(
                containerColor = if (diagnostics.hasAnyBlocker) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                modifier = Modifier.testTag("settings_why_no_notif_card")
            ) {
                DiagnosticStatusRow(
                    title = "Update notifications setting",
                    detail = if (diagnostics.updateNotificationsEnabled) "Enabled" else "Turned off in DroidHub Settings",
                    isOk = diagnostics.updateNotificationsEnabled,
                    actionLabel = if (!diagnostics.updateNotificationsEnabled) "Fix" else null,
                    onAction = { viewModel.setUpdateNotifications(true) }
                )
                Spacer(Modifier.height(DsSpace.sm))
                DiagnosticStatusRow(
                    title = "Notification permission",
                    detail = if (diagnostics.hasPermission) "Granted (POST_NOTIFICATIONS)" else "Denied — Android won't display alerts",
                    isOk = diagnostics.hasPermission,
                    actionLabel = if (!diagnostics.hasPermission) "Fix" else null,
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
                Spacer(Modifier.height(DsSpace.sm))
                val channelOk = diagnostics.systemNotificationsEnabled && !diagnostics.isChannelBlocked
                DiagnosticStatusRow(
                    title = "System & 'App updates' channel",
                    detail = when {
                        !diagnostics.systemNotificationsEnabled -> "Blocked at app level in Android settings"
                        diagnostics.isChannelBlocked -> "Channel muted or turned off"
                        else -> "Active (ready to alert)"
                    },
                    isOk = channelOk,
                    actionLabel = if (!channelOk) "Fix" else null,
                    onAction = {
                        val intent = if (!diagnostics.systemNotificationsEnabled) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                        } else {
                            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                putExtra(Settings.EXTRA_CHANNEL_ID, AppUpdateNotificationManager.CHANNEL_ID)
                            }
                        }
                        runCatching { systemSettingsLauncher.launch(intent) }
                    }
                )
                Spacer(Modifier.height(DsSpace.sm))
                DiagnosticStatusRow(
                    title = "Battery optimization",
                    detail = if (diagnostics.ignoringBatteryOptimizations) {
                        "Unrestricted — background checks run reliably"
                    } else {
                        "Restricted — system may delay 6h background worker"
                    },
                    isOk = diagnostics.ignoringBatteryOptimizations,
                    actionLabel = if (!diagnostics.ignoringBatteryOptimizations) "Fix" else null,
                    onAction = {
                        val batteryIntent = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        runCatching { systemSettingsLauncher.launch(batteryIntent) }
                            .onFailure { runCatching { systemSettingsLauncher.launch(fallback) } }
                    }
                )
                Spacer(Modifier.height(DsSpace.sm))
                DiagnosticStatusRow(
                    title = "Network (Wi-Fi only)",
                    detail = when {
                        !diagnostics.wifiOnlySetting -> "Any internet connection allowed"
                        diagnostics.isUnmeteredWifiConnected -> "Connected to unmetered Wi-Fi"
                        else -> "Waiting for unmetered Wi-Fi connection"
                    },
                    isOk = !diagnostics.wifiOnlySetting || diagnostics.isUnmeteredWifiConnected
                )
                Spacer(Modifier.height(DsSpace.sm))
                DiagnosticStatusRow(
                    title = "Power (Only while charging)",
                    detail = when {
                        !diagnostics.chargingOnlySetting -> "Runs on battery or charger"
                        diagnostics.isCharging -> "Device is charging"
                        else -> "Waiting for charger before running background check"
                    },
                    isOk = !diagnostics.chargingOnlySetting || diagnostics.isCharging
                )
                Spacer(Modifier.height(DsSpace.sm))
                DiagnosticStatusRow(
                    title = "Background scheduler",
                    detail = diagnostics.workerStateLabel,
                    isOk = diagnostics.intervalHours > 0 && !diagnostics.workerStateLabel.contains("Failed") && !diagnostics.workerStateLabel.contains("Cancelled")
                )
                Spacer(Modifier.height(DsSpace.sm))
                DiagnosticStatusRow(
                    title = "Quiet hours & pending queue",
                    detail = buildString {
                        append(if (diagnostics.quietHoursActive) "Quiet hours active right now" else "Quiet hours inactive")
                        append(" · ")
                        append("${diagnostics.pendingUpdatesCount} pending update${if (diagnostics.pendingUpdatesCount == 1) "" else "s"}")
                    },
                    isOk = !diagnostics.quietHoursActive
                )

                Spacer(Modifier.height(DsSpace.md))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(Modifier.height(DsSpace.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                ) {
                    OutlinedButton(
                        onClick = viewModel::refreshNotificationDiagnostics,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_notif_diag_refresh_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(DsSpace.xs))
                        Text("Refresh")
                    }
                    FilledTonalButton(
                        onClick = viewModel::sendTestNotification,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_send_test_notif_btn")
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(DsSpace.xs))
                        Text("Send test alert")
                    }
                }
            }
        }
    }

    if (showNotifRationale && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AlertDialog(
            onDismissRequest = { showNotifRationale = false },
            title = { Text("Allow update notifications") },
            text = { Text("DroidHub needs notification permission on Android 13+ to alert you when updates are ready for your catalog, MicroG, or saved apps.") },
            confirmButton = {
                Button(onClick = {
                    showNotifRationale = false
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showNotifRationale = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DiagnosticStatusRow(
    title: String,
    detail: String,
    isOk: Boolean,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        Icon(
            imageVector = if (isOk) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = if (isOk) "OK" else "Needs attention",
            tint = if (isOk) DsColors.Success else DsColors.Warning,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = detail,
                style = DsType.bodySecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(actionLabel, style = DsType.label)
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = DsSpace.md)) {
            Text(title, style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong), color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsRadioRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = DsSpace.sm, vertical = DsSpace.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(DsSpace.sm))
        Column(Modifier.weight(1f)) {
            Text(title, style = DsType.body, color = MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = DsSpace.lg),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

private fun formatHour(hour: Int): String = String.format(Locale.US, "%02d:00", hour.coerceIn(0, 23))

private fun openWhatsAppCommunity(context: Context) {
    val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse(WHATSAPP_COMMUNITY_URL)).apply {
        setPackage("com.whatsapp")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (!runCatching { context.startActivity(waIntent); true }.getOrDefault(false)) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(WHATSAPP_COMMUNITY_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

private fun openDeveloperInstagram(context: Context) {
    val igIntent = Intent(Intent.ACTION_VIEW, Uri.parse(INSTAGRAM_APP_URL)).apply {
        setPackage("com.instagram.android")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (!runCatching { context.startActivity(igIntent); true }.getOrDefault(false)) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(INSTAGRAM_WEB_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
